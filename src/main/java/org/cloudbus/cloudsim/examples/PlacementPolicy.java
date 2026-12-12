package org.cloudbus.cloudsim.examples;

import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Vm;
import org.cloudbus.cloudsim.VmAllocationPolicy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

abstract class PlacementPolicy extends VmAllocationPolicy {
    private final Map<String, Host> allocatedHosts = new HashMap<>();
    private final Map<Integer, Host> initialPlacement = new HashMap<>();

    PlacementPolicy(List<Host> hosts) {
        super(hosts);
    }

    abstract String name();

    static boolean fits(Host host, Vm vm) {
        // All experiment PEs have the same speed, and every vCPU requests that speed.
        return !host.isFailed()
                && freePes(host) >= vm.getNumberOfPes()
                && host.getStorage() >= vm.getSize()
                && host.isSuitableForVm(vm);
    }

    private static int freePes(Host host) {
        return host.getNumberOfPes()
                - host.getVmList().stream().mapToInt(Vm::getNumberOfPes).sum();
    }

    static double remainingFraction(Host host, Vm vm) {
        double cpu = (freePes(host) - vm.getNumberOfPes()) / (double) host.getNumberOfPes();
        double ram = (host.getRamProvisioner().getAvailableRam() - vm.getRam())
                / (double) host.getRam();
        return (cpu + ram) / 2.0;
    }

    @Override
    public boolean allocateHostForVm(Vm vm, Host host) {
        return !allocatedHosts.containsKey(vm.getUid()) && fits(host, vm) && place(vm, host);
    }

    boolean place(Vm vm, Host host) {
        if (!host.vmCreate(vm)) {
            return false;
        }
        allocatedHosts.put(vm.getUid(), host);
        initialPlacement.put(vm.getId(), host);
        return true;
    }

    Host initialHost(Vm vm) {
        return initialPlacement.get(vm.getId());
    }

    @Override
    public void deallocateHostForVm(Vm vm) {
        Host host = allocatedHosts.remove(vm.getUid());
        if (host != null) {
            host.vmDestroy(vm);
        }
    }

    @Override
    public Host getHost(Vm vm) {
        return allocatedHosts.get(vm.getUid());
    }

    @Override
    public Host getHost(int vmId, int userId) {
        return allocatedHosts.get(Vm.getUid(userId, vmId));
    }

    @Override
    public List<Map<String, Object>> optimizeAllocation(List<? extends Vm> vmList) {
        return List.of();
    }
}
