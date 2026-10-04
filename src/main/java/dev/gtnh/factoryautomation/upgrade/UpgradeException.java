package dev.gtnh.factoryautomation.upgrade;

public final class UpgradeException extends Exception {

    private static final long serialVersionUID = 1L;
    public final UpgradeFailure failure;

    public UpgradeException(UpgradeFailure failure) {
        super(failure.name());
        this.failure = failure;
    }
}
