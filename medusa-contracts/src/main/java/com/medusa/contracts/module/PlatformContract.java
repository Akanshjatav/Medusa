package com.medusa.contracts.module;

/**
 * Version of the contracts in this package. The major number changes only when existing modules
 * would break; a module works with a platform that has the same major number.
 */
public final class PlatformContract {

    /**
     * Pass this to {@link ModuleDescriptor}. The compiler copies it into the module, so the
     * descriptor keeps the version the module was built against.
     */
    public static final String VERSION = "1.8";

    private PlatformContract() {
    }
}
