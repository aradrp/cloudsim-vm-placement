package org.cloudbus.cloudsim.examples;

import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Vm;

import java.util.Comparator;
import java.util.List;

public final class BestFitPolicy extends PlacementPolicy {
    public BestFitPolicy(List<Host> hosts) {
        super(hosts);
    }

    @Override
    String name() {
        return "Best-Fit";
    }

    @Override
    public boolean allocateHostForVm(Vm vm) {
        return this.<Host>getHostList().stream()
                .filter(host -> fits(host, vm))
                .min(Comparator.comparingDouble((Host host) -> remainingFraction(host, vm))
                        .thenComparingInt(Host::getId))
                .filter(host -> allocateHostForVm(vm, host))
                .isPresent();
    }
}
