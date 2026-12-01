package de.vantrex.skysens.client.update.config;

import com.google.gson.annotations.Expose;
import de.vantrex.skysens.client.config.annotation.ConfirmEnable;
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean;
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption;

public class UpdatesAccordion {

    @ConfigOption(name = "Auto-Update to Dev Builds", desc = "At game launch, download the latest SkySens development "
            + "build from GitHub and ask whether to install it. It is installed when you close the game. Dev builds "
            + "are untested and can be unstable")
    @ConfigEditorBoolean
    @ConfirmEnable(title = "Enable automatic dev build updates?",
            message = "Every time the game starts, SkySens will check GitHub for the latest development build and "
                    + "download it automatically in the background.\n\n"
                    + "You are asked before an update is installed. It is installed when you close the game and runs "
                    + "from the next launch.\n\n"
                    + "Dev builds are untested and can be unstable. If a launcher (Modrinth App, CurseForge, ...) "
                    + "manages your mods, it may not know about the replaced jar.",
            confirmText = "Enable auto-updates")
    @Expose
    public boolean autoUpdateDevBuilds = false;
}
