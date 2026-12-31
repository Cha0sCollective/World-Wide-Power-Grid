package org.cha0scollective.wwpg.compat.tfmg;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TfmgCompatibilityTest {
    @Test void preserveOriginalAndUnknownIntegrations() {
        assertTrue(TfmgCompatibility.useLegacyBridge(true, true, false));
        assertTrue(TfmgCompatibility.useLegacyBridge(true, true, true));
        assertTrue(TfmgCompatibility.useLegacyBridge(true, false, false));
    }
    @Test void skipOnlyTheCeeForkWithoutLegacyApi() {
        assertFalse(TfmgCompatibility.useLegacyBridge(true, false, true));
        assertFalse(TfmgCompatibility.useLegacyBridge(false, true, false));
        assertFalse(TfmgCompatibility.useLegacyBridge(false, false, true));
    }
}
