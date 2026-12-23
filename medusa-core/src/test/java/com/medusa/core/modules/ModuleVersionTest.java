package com.medusa.core.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class ModuleVersionTest {

    @Test
    void fitsTheSameMajorVersionFromTheMinimumOn() {
        ModuleVersion minimum = ModuleVersion.parse("1.2.0");

        assertThat(ModuleVersion.parse("1.2.0").fits(minimum)).isTrue();
        assertThat(ModuleVersion.parse("1.10.0").fits(minimum)).isTrue();
        assertThat(ModuleVersion.parse("1.1.9").fits(minimum)).isFalse();
        assertThat(ModuleVersion.parse("2.0.0").fits(minimum)).isFalse();
        assertThat(ModuleVersion.parse("1.2.0-rc.1").fits(minimum)).isFalse();
        assertThat(ModuleVersion.parse("1.2.0").fits(ModuleVersion.parse("1.2.0-rc.1"))).isTrue();
    }

    @Test
    void readsOnlyVersionsSuchAs120() {
        assertThatIllegalArgumentException().isThrownBy(() -> ModuleVersion.parse("1.2"));
        assertThatIllegalArgumentException().isThrownBy(() -> ModuleVersion.parse(null));
        assertThat(ModuleVersion.describeMinimum("2.3.1")).isEqualTo("2.3.1 or a later 2.x version");
    }
}
