package np;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The original binding hook is called once when a supported network is compiled. */
public final class ProbeOutput {
    private static final Logger LOGGER = LoggerFactory.getLogger("wwpg.experimental.klu");
    private static boolean announced;

    private ProbeOutput() {}

    public static synchronized void bound(int rows, int models) {
        if (!announced && models > 0) {
            LOGGER.info("WWPG C40 model handling active for {} electrical devices on {} solver rows", models, rows);
            announced = true;
        }
    }
}
