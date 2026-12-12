package org.cloudbus.cloudsim.examples;

import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Vm;

import java.util.List;

public final class FirstFitPolicy extends PlacementPolicy {
    public FirstFitPolicy(List<Host> hosts) {
        super(hosts);
    }

    @Override
    String name() {
        return "First-Fit";
    }

    @Override
    public boolean allocateHostForVm(Vm vm) {
        for (Host host : this.<Host>getHostList()) {
            if (allocateHostForVm(vm, host)) {
                return true;
            }
        }
        return false;
    }
}
