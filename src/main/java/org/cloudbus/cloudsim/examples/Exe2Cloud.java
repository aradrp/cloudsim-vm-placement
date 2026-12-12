package org.cloudbus.cloudsim.examples;

import org.cloudbus.cloudsim.Cloudlet;
import org.cloudbus.cloudsim.CloudletScheduler;
import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.cloudbus.cloudsim.CloudletSchedulerTimeShared;
import org.cloudbus.cloudsim.Datacenter;
import org.cloudbus.cloudsim.DatacenterBroker;
import org.cloudbus.cloudsim.DatacenterCharacteristics;
import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.Pe;
import org.cloudbus.cloudsim.Storage;
import org.cloudbus.cloudsim.UtilizationModel;
import org.cloudbus.cloudsim.UtilizationModelFull;
import org.cloudbus.cloudsim.Vm;
import org.cloudbus.cloudsim.VmScheduler;
import org.cloudbus.cloudsim.VmSchedulerSpaceShared;
import org.cloudbus.cloudsim.VmSchedulerTimeShared;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.provisioners.BwProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.PeProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.RamProvisionerSimple;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Function;

public final class Exe2Cloud {
    private static final List<Function<List<Host>, PlacementPolicy>> POLICIES =
            List.of(FirstFitPolicy::new, BestFitPolicy::new, WorstFitPolicy::new);

    private static final String[] METRICS = {
            "active_hosts", "host_cpu_mean_pct", "host_cpu_sd_pct",
            "host_ram_mean_pct", "host_ram_sd_pct", "makespan_s", "mean_response_s", "energy_wh"
    };

    private static final String RUN_COLUMNS =
            "scenario,policy,seed,host_count,vm_requested,vm_placed,cloudlets_requested,cloudlets_success";

    private record Run(Scenario scenario, String policy, int placed, int success, double[] metrics) {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2 || !args[0].matches("[0-9]{4,20}")) {
            throw new IllegalArgumentException("Usage: Exe2Cloud STUDENT_ID [RESULTS_DIRECTORY]");
        }
        String studentId = args[0];
        int seed = Integer.parseInt(studentId.substring(studentId.length() - 4));
        Path output = Path.of(args.length == 2 ? args[1] : "results");
        Path logs = Files.createDirectories(output.resolve("logs"));
        Scenario personal = Scenario.personalized(seed, seed, false);

        System.out.printf(Locale.ROOT, "Student ID %s | seed %04d | %d hosts | %d VMs | %d cloudlets%n",
                studentId, seed, personal.hosts(), personal.vms(), personal.lengths().length);
        printConsoleHeader();

        try (PrintStream legacy = stream(logs.resolve("original-starter.log"))) {
            Log.setOutput(legacy);
            Exe2.main(new String[0]);
        } finally {
            Log.setOutput(System.out);
        }

        List<Run> runs = new ArrayList<>();
        try (PrintStream runCsv = stream(output.resolve("runs.csv"));
             PrintStream hostCsv = stream(output.resolve("hosts.csv"));
             PrintStream vmCsv = stream(output.resolve("vms.csv"));
             PrintStream cloudletCsv = stream(output.resolve("cloudlets.csv"))) {
            runCsv.println(RUN_COLUMNS + "," + String.join(",", METRICS));
            hostCsv.println("scenario,policy,seed,host_id,host_type,host_pes,host_ram_mb,"
                    + "placed_vms,vm_pes_reserved,vm_ram_reserved_mb,work_mi,"
                    + "cpu_util_pct,ram_util_pct,energy_wh");
            vmCsv.println("scenario,policy,seed,vm_id,vm_type,vm_pes,vm_ram_mb,host_id");
            cloudletCsv.println("scenario,policy,seed,cloudlet_id,vm_id,host_id,status,length_mi,"
                    + "arrival_s,datacenter_submit_s,start_s,finish_s,response_s");

            for (boolean spaceShared : new boolean[] {false, true}) {
                run(Scenario.baseline(spaceShared), FirstFitPolicy::new, logs, hostCsv, vmCsv, cloudletCsv, runs);
            }
            for (int offset = 0; offset < 5; offset++) {
                Scenario trial = Scenario.personalized(seed, seed + offset, false);
                for (var policy : POLICIES) {
                    run(trial, policy, logs, hostCsv, vmCsv, cloudletCsv, runs);
                }
            }
            Scenario doubled = Scenario.personalized(seed, seed, true);
            for (var policy : POLICIES) {
                run(doubled, policy, logs, hostCsv, vmCsv, cloudletCsv, runs);
            }
            for (Run run : runs) {
                runCsv.print(key(run.scenario(), run.policy()) + ","
                        + run.scenario().hosts() + "," + run.scenario().vms() + "," + run.placed()
                        + "," + run.scenario().lengths().length + "," + run.success());
                writeValues(runCsv, run.metrics());
            }
        }
        writeSummary(output.resolve("summary.csv"), runs);
        System.out.printf("Completed %d measured runs plus the original starter.%n", runs.size());
        System.out.println("Logs and CSV files: " + output.toAbsolutePath().normalize());
        if (runs.stream().anyMatch(run -> run.placed() != run.scenario().vms()
                || run.success() != run.scenario().lengths().length)) {
            throw new IllegalStateException("Some VMs or cloudlets failed. See the logs and runs.csv.");
        }
    }

    private static void run(Scenario scenario, Function<List<Host>, PlacementPolicy> factory,
                            Path logs, PrintStream hostCsv, PrintStream vmCsv, PrintStream cloudletCsv,
                            List<Run> runs) throws Exception {
        List<Host> hosts = createHosts(scenario);
        PlacementPolicy policy = factory.apply(hosts);
        String prefix = key(scenario, policy.name());
        Path file = logs.resolve(prefix.replace(',', '_') + ".log");

        try (PrintStream log = stream(file)) {
            Log.setOutput(log);
            log.printf("Scenario %s | seed %d | %d hosts | %d VMs | %d cloudlets | %s%n",
                    scenario.kind(), scenario.seed(), scenario.hosts(), scenario.vms(),
                    scenario.lengths().length, scenario.spaceShared() ? "SpaceShared" : "TimeShared");
            Calendar clock = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            clock.clear();
            clock.set(2000, Calendar.JANUARY, 1);
            CloudSim.init(1, clock, false);
            createDatacenter(hosts, policy);
            DatacenterBroker broker = new DatacenterBroker("Broker");
            List<Vm> vms = createVms(broker.getId(), scenario);
            List<Cloudlet> cloudlets = createCloudlets(broker.getId(), scenario);
            broker.submitVmList(vms);
            broker.submitCloudletList(cloudlets);
            for (Cloudlet cloudlet : cloudlets) {
                broker.bindCloudletToVm(cloudlet.getCloudletId(), cloudlet.getCloudletId() % scenario.vms());
            }
            CloudSim.startSimulation();
            CloudSim.stopSimulation();

            Run result = writeResults(scenario, hosts, policy, vms, cloudlets, log, hostCsv, vmCsv, cloudletCsv);
            runs.add(result);
            printConsoleResult(result);
        } finally {
            Log.setOutput(System.out);
        }
    }

    private static List<Host> createHosts(Scenario scenario) {
        List<Host> hosts = new ArrayList<>();
        for (int hostId = 0; hostId < scenario.hosts(); hostId++) {
            Scenario.HostType type = scenario.hostType(hostId);
            List<Pe> pes = new ArrayList<>();
            for (int peId = 0; peId < type.pes; peId++) {
                pes.add(new Pe(peId, new PeProvisionerSimple(Scenario.PE_MIPS)));
            }
            VmScheduler scheduler = scenario.spaceShared()
                    ? new VmSchedulerSpaceShared(pes) : new VmSchedulerTimeShared(pes);
            hosts.add(new Host(hostId, new RamProvisionerSimple(type.ramMb),
                    new BwProvisionerSimple(Scenario.HOST_BW), Scenario.HOST_STORAGE_MB, pes, scheduler));
        }
        return hosts;
    }

    private static void createDatacenter(List<Host> hosts, PlacementPolicy policy) throws Exception {
        DatacenterCharacteristics characteristics = new DatacenterCharacteristics(
                "x86", "Linux", "Xen", hosts, 10.0, 3.0, 0.05, 0.1, 0.1);
        new Datacenter("Datacenter_0", characteristics, policy, new LinkedList<Storage>(), 0);
    }

    private static List<Vm> createVms(int owner, Scenario scenario) {
        List<Vm> vms = new ArrayList<>();
        for (int vmId = 0; vmId < scenario.vms(); vmId++) {
            Scenario.VmType type = scenario.vmType(vmId);
            CloudletScheduler scheduler = scenario.spaceShared()
                    ? new CloudletSchedulerSpaceShared() : new CloudletSchedulerTimeShared();
            vms.add(new Vm(vmId, owner, Scenario.PE_MIPS, type.pes, type.ramMb,
                    type.bandwidth, type.storageMb, "Xen", scheduler));
        }
        return vms;
    }

    private static List<Cloudlet> createCloudlets(int owner, Scenario scenario) {
        List<Cloudlet> cloudlets = new ArrayList<>();
        UtilizationModel full = new UtilizationModelFull();
        for (int id = 0; id < scenario.lengths().length; id++) {
            Cloudlet cloudlet = new Cloudlet(id, scenario.lengths()[id], 1, 300, 300, full, full, full);
            cloudlet.setUserId(owner);
            cloudlets.add(cloudlet);
        }
        return cloudlets;
    }

    private static Run writeResults(Scenario scenario, List<Host> hosts, PlacementPolicy policy,
                                    List<Vm> vms, List<Cloudlet> cloudlets, PrintStream log,
                                    PrintStream hostCsv, PrintStream vmCsv, PrintStream cloudletCsv) {
        String prefix = key(scenario, policy.name());
        int[] vmHost = new int[vms.size()];
        int[] hostVmCount = new int[hosts.size()];
        int[] reservedPes = new int[hosts.size()];
        int[] reservedRam = new int[hosts.size()];
        long[] work = new long[hosts.size()];
        int placed = 0;

        for (Vm vm : vms) {
            int id = vm.getId();
            Host host = policy.initialHost(vm);
            vmHost[id] = host == null ? -1 : host.getId();
            if (host != null) {
                int hostId = host.getId();
                placed++;
                hostVmCount[hostId]++;
                reservedPes[hostId] += vm.getNumberOfPes();
                reservedRam[hostId] += vm.getRam();
            }
            vmCsv.printf(Locale.ROOT, "%s,%d,%s,%d,%d,%d%n", prefix, id,
                    scenario.vmType(id), vm.getNumberOfPes(), vm.getRam(), vmHost[id]);
        }

        double makespan = 0;
        double responseSum = 0;
        int successCount = 0;
        log.println();
        log.println("Cloudlet  VM  Host  Status       Length(MI)   DC submit(s)  Start(s)  Finish(s)  Response(s)");
        for (Cloudlet cloudlet : cloudlets) {
            int vmId = cloudlet.getVmId();
            int hostId = vmHost[vmId];
            boolean success = cloudlet.getCloudletStatus() == Cloudlet.SUCCESS;
            long length = cloudlet.getCloudletLength();
            double submit = success ? cloudlet.getSubmissionTime() : Double.NaN;
            double start = success ? cloudlet.getExecStartTime() : Double.NaN;
            double finish = success ? cloudlet.getFinishTime() : Double.NaN;
            // Every cloudlet arrives at the broker at t=0 seconds.
            if (success) {
                successCount++;
                makespan = Math.max(makespan, finish);
                responseSum += finish;
                work[hostId] += length;
            }
            String status = cloudlet.getCloudletStatusString().replace(' ', '_');
            log.printf(Locale.ROOT, "%8d %3d %5d  %-12s %10d %14.3f %9.3f %10.3f %12.3f%n",
                    cloudlet.getCloudletId(), vmId, hostId, status, length, submit, start, finish, finish);
            cloudletCsv.printf(Locale.ROOT, "%s,%d,%d,%d,%s,%d,0,%.6f,%.6f,%.6f,%.6f%n",
                    prefix, cloudlet.getCloudletId(), vmId, hostId, status, length, submit, start, finish, finish);
        }

        double[] cpu = new double[hosts.size()];
        double[] ram = new double[hosts.size()];
        double totalEnergy = 0;
        int active = 0;
        for (int i = 0; i < hosts.size(); i++) {
            Scenario.HostType type = scenario.hostType(i);
            double busyEquivalentSeconds = work[i] / (double) (type.pes * Scenario.PE_MIPS);
            cpu[i] = makespan > 0 ? 100 * busyEquivalentSeconds / makespan : 0;
            ram[i] = 100 * reservedRam[i] / (double) type.ramMb;
            double energy = 0;
            if (hostVmCount[i] > 0) {
                active++;
                energy = (type.idleWatts * makespan
                        + (type.maxWatts - type.idleWatts) * busyEquivalentSeconds) / 3600.0;
            }
            totalEnergy += energy;
            hostCsv.printf(Locale.ROOT, "%s,%d,%s,%d,%d,%d,%d,%d,%d,%.6f,%.6f,%.6f%n",
                    prefix, i, type, type.pes, type.ramMb, hostVmCount[i], reservedPes[i],
                    reservedRam[i], work[i], cpu[i], ram[i], energy);
        }

        double response = successCount > 0 ? responseSum / successCount : Double.NaN;
        double[] metrics = {active, mean(cpu), sd(cpu, false), mean(ram), sd(ram, false),
                successCount > 0 ? makespan : Double.NaN, response, totalEnergy};
        log.printf(Locale.ROOT, "%nVMs placed: %d/%d | Cloudlets successful: %d/%d%n",
                placed, vms.size(), successCount, cloudlets.size());
        for (int metric = 0; metric < METRICS.length; metric++) {
            log.printf(Locale.ROOT, "%s = %.6f%n", METRICS[metric], metrics[metric]);
        }
        return new Run(scenario, policy.name(), placed, successCount, metrics);
    }

    private static void writeSummary(Path path, List<Run> runs) throws IOException {
        try (PrintStream out = stream(path)) {
            out.print("scenario,policy,seed_count");
            for (String metric : METRICS) {
                out.print("," + metric + "_mean_across_seeds," + metric + "_sample_sd_across_seeds");
            }
            out.println();
            for (var factory : POLICIES) {
                String policy = factory.apply(List.of()).name();
                List<Run> selected = runs.stream()
                        .filter(run -> run.scenario().kind().equals("personal") && run.policy().equals(policy))
                        .toList();
                out.print("personal," + policy + "," + selected.size());
                for (int i = 0; i < METRICS.length; i++) {
                    int metric = i;
                    double[] values = selected.stream().mapToDouble(run -> run.metrics()[metric]).toArray();
                    out.printf(Locale.ROOT, ",%.6f,%.6f", mean(values), sd(values, true));
                }
                out.println();
            }
        }
    }

    private static double mean(double[] values) {
        return Arrays.stream(values).average().orElse(Double.NaN);
    }

    private static double sd(double[] values, boolean sample) {
        double mean = mean(values);
        double sumSquares = Arrays.stream(values).map(value -> (value - mean) * (value - mean)).sum();
        return Math.sqrt(sumSquares / (values.length - (sample ? 1 : 0)));
    }

    private static String key(Scenario scenario, String policy) {
        return scenario.kind() + "," + policy + "," + scenario.seed();
    }

    private static void writeValues(PrintStream out, double[] values) {
        for (double value : values) {
            out.printf(Locale.ROOT, ",%.6f", value);
        }
        out.println();
    }

    private static PrintStream stream(Path path) throws IOException {
        return new PrintStream(Files.newOutputStream(path), false, StandardCharsets.UTF_8);
    }

    private static void printConsoleHeader() {
        System.out.printf("%-15s %-10s %5s %7s %11s %7s %10s %11s %10s%n",
                "Scenario", "Policy", "Seed", "VMs", "Cloudlets", "Active", "Span(s)", "Resp(s)", "Wh");
    }

    private static void printConsoleResult(Run run) {
        double[] m = run.metrics();
        System.out.printf(Locale.ROOT, "%-15s %-10s %5d %3d/%-3d %5d/%-5d %7.0f %10.3f %11.3f %10.3f%n",
                run.scenario().kind(), run.policy(), run.scenario().seed(), run.placed(), run.scenario().vms(),
                run.success(), run.scenario().lengths().length, m[0], m[5], m[6], m[7]);
    }
}
