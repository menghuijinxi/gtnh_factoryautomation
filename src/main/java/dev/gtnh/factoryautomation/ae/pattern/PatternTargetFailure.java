package dev.gtnh.factoryautomation.ae.pattern;

/** Prefer the failure of a more closely matching destination over an unrelated machine's wrong mode. */
enum PatternTargetFailure {

    UNFORMED("pattern_target_unformed", 10),
    MODE("pattern_target_mode_mismatch", 20),
    UNSUPPORTED("pattern_target_conditions_unsupported", 25),
    COMPRESSOR_REQUIRED("pattern_target_compressor_required", 30),
    HIP_REQUIRED("pattern_target_hip_required", 30),
    BLACK_HOLE_REQUIRED("pattern_target_black_hole_required", 30),
    POWER("pattern_target_power_insufficient", 40),
    TIER("pattern_target_tier_insufficient", 50),
    CAPACITY("pattern_target_input_capacity", 55),
    OVERHEATED("pattern_target_overheated", 60),
    PATH("pattern_target_input_path", 65),
    SPECIAL_SLOT("pattern_target_special_slot", 70),
    CATALYST("pattern_target_catalyst_missing", 75),
    AMBIGUOUS("pattern_target_ambiguous", 80);

    final String code;
    final int priority;

    PatternTargetFailure(String code, int priority) {
        this.code = code;
        this.priority = priority;
    }
}
