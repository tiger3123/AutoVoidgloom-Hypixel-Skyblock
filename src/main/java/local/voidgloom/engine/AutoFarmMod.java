package local.voidgloom.engine;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AutoFarmMod implements ClientModInitializer {
    public static final String MOD_ID = "autovoidgloom";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        KeyInputHandler.register();
    }
}
