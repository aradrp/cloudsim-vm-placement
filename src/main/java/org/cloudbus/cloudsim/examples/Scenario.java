package org.cloudbus.cloudsim.examples;

import java.util.Random;

record Scenario(
        String kind, int seed, int hosts, int vms, long[] lengths,
        boolean spaceShared, boolean baseline) {

    static final int PE_MIPS = 1000;
    static final int GIB = 1024;
    static final long HOST_BW = 100_000;
    static final long HOST_STORAGE_MB = 1_000_000;

    enum VmType {
        SMALL(1, 2, 1000, 10_000),
        MEDIUM(1, 4, 2000, 20_000),
        LARGE(2, 8, 4000, 40_000),
        BASELINE(1, 0, 1000, 1000);

        final int pes;
        final int ramMb;
        final long bandwidth;
        final long storageMb;

        VmType(int pes, int ramGib, long bandwidth, long storageMb) {
            this.pes = pes;
            this.ramMb = ramGib == 0 ? 512 : ramGib * GIB;
            this.bandwidth = bandwidth;
            this.storageMb = storageMb;
        }
    }

    enum HostType {
        SMALL(8, 32, 70, 150),
        LARGE(16, 64, 110, 240),
        BASELINE(2, 2, 70, 150);

        final int pes;
        final int ramMb;
        final double idleWatts;
        final double maxWatts;

        HostType(int pes, int ramGib, double idleWatts, double maxWatts) {
            this.pes = pes;
            this.ramMb = ramGib * GIB;
            this.idleWatts = idleWatts;
            this.maxWatts = maxWatts;
        }
    }

    static Scenario baseline(boolean spaceShared) {
        return new Scenario(spaceShared ? "baseline-space" : "baseline-time",
                0, 2, 4, new long[] {4000, 4000, 4000, 4000, 4000, 4000, 4000, 4000},
                spaceShared, true);
    }

    static Scenario personalized(int studentSeed, int seed, boolean doubleVms) {
        int hosts = 10 + (studentSeed % 6) * 2;
        int standardVms = hosts * (2 + studentSeed % 3);
        int cloudlets = standardVms * (5 + studentSeed % 4);
        Random random = new Random(seed);
        long[] lengths = random.ints(cloudlets, 8000, 24001).asLongStream().toArray();
        return new Scenario(doubleVms ? "double-vms" : "personal", seed, hosts,
                doubleVms ? 2 * standardVms : standardVms, lengths, true, false);
    }

    HostType hostType(int hostId) {
        if (baseline) {
            return HostType.BASELINE;
        }
        return hostId < hosts / 2 ? HostType.SMALL : HostType.LARGE;
    }

    VmType vmType(int vmId) {
        if (baseline) {
            return VmType.BASELINE;
        }
        return switch (vmId % 3) {
            case 0 -> VmType.SMALL;
            case 1 -> VmType.MEDIUM;
            default -> VmType.LARGE;
        };
    }
}
