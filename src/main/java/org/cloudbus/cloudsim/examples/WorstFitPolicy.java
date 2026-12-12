package org.cloudbus.cloudsim.examples;

import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Vm;

import java.util.Comparator;
import java.util.List;

public final class WorstFitPolicy extends PlacementPolicy {
    public WorstFitPolicy(List<Host> hosts) {
        super(hosts);
    }

    @Override
    String name() {
        return "Worst-Fit";
    }

    @Override
    public boolean allocateHostForVm(Vm vm) {
        Comparator<Host> mostFreeFirst = Comparator
                .comparingDouble((Host host) -> remainingFraction(host, vm)).reversed();
        return this.<Host>getHostList().stream()
                .filter(host -> fits(host, vm))
                .min(mostFreeFirst.thenComparingInt(Host::getId))
                .filter(host -> allocateHostForVm(vm, host))
                .isPresent();
    }
}
