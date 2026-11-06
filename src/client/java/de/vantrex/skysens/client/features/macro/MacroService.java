package de.vantrex.skysens.client.features.macro;

import de.vantrex.skysens.client.features.macro.model.MacroFormatUpgrader;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import de.vantrex.skysens.client.features.macro.analysis.GraphValidator;
import de.vantrex.skysens.client.features.macro.analysis.KeybindConflicts;
import de.vantrex.skysens.client.features.macro.analysis.ValidationResult;
import de.vantrex.skysens.client.skyblock.mayor.MayorService;
import de.vantrex.skysens.client.features.macro.analysis.NodeIssue;
import de.vantrex.skysens.client.features.macro.engine.MacroEngine;
import de.vantrex.skysens.client.util.ClientUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import de.vantrex.skysens.client.features.macro.engine.TriggerIndex;
import de.vantrex.skysens.client.features.macro.model.Connection;
import de.vantrex.skysens.client.features.macro.model.MacroJson;
import de.vantrex.skysens.client.features.macro.model.MacroNode;
import de.vantrex.skysens.client.features.macro.model.Workflow;
import de.vantrex.skysens.client.features.macro.node.NodeType;
import de.vantrex.skysens.client.features.macro.node.NodeTypes;
import de.vantrex.skysens.client.persistence.RepositoryRegistry;
import de.vantrex.skysens.client.features.macro.action.placeholder.PlaceholderRenderer;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Owns the parsed workflows and the trigger index. The repository holds the raw JSON they are parsed from. */
public final class MacroService {

    private static final MacroService INSTANCE = new MacroService();

    private static final Logger LOGGER = LoggerFactory.getLogger("skysens");

    @Getter
    private List<Workflow> workflows = new ArrayList<>();
    @Getter
    private TriggerIndex triggerIndex = TriggerIndex.EMPTY;
    private final Map<String, Long> lastConflictAnnounced = new HashMap<>();
    /**
     * Computed lazily (null = stale): validation builds messages with key names, which come from GLFW, and the first
     * parse runs during mod init, before GLFW is initialised. Calling GLFW that early crashes the game on startup.
     */
    private @Nullable ValidationResult validation;
    private boolean usesMayor;
    /** The saved file was written by a newer SkySens: it is used as far as possible but never overwritten. */
    private int newerFormatVersion;
    private boolean newerFormatWarned;

    public static MacroService getInstance() {
        return INSTANCE;
    }

    /** Parses the loaded repository. Call after RepositoryRegistry.loadRepositories(). */
    public void init() {
        this.parse();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            MacroEngine.getInstance().tick();
            if (this.usesMayor) {
                MayorService.getInstance().refreshIfNeeded();
            }
        });
    }

    /** Re-reads the repository file from disk (discarding unsaved in-memory changes) and parses it again. */
    public void reload() {
        RepositoryRegistry.reloadMacroRepository();
        this.parse();
    }

    /**
     * Replaces the workflows, writes them into the repository and saves it. Returns false when the file was not
     * written because it comes from a newer SkySens (the changes then only last until the game is closed).
     */
    public boolean commit(List<Workflow> newWorkflows) {
        this.workflows = new ArrayList<>(newWorkflows);
        if (this.newerFormatVersion > 0) {
            this.rebuildIndex();
            this.announceConflicts();
            if (!this.newerFormatWarned) {
                this.newerFormatWarned = true;
                ClientUtil.sendPrefixed("§cMacros not saved: the macro file was written by a newer SkySens (format version "
                        + this.newerFormatVersion + "). Update SkySens to save changes.");
            }
            return false;
        }
        final MacroRepository repository = RepositoryRegistry.MACRO_REPOSITORY;
        repository.version = MacroJson.CURRENT_VERSION;
        repository.workflows = MacroJson.workflowsToRaw(this.workflows);
        RepositoryRegistry.saveRepository(repository);
        this.rebuildIndex();
        this.announceConflicts();
        return true;
    }

    private void parse() {
        final MacroRepository repository = RepositoryRegistry.MACRO_REPOSITORY;
        List<? extends JsonElement> raw = repository.workflows;
        // never write back a file from a newer version: that would stamp it as ours and lose what we don't know
        this.newerFormatVersion = repository.version > MacroJson.CURRENT_VERSION ? repository.version : 0;
        repository.readOnly = this.newerFormatVersion > 0;
        if (this.newerFormatVersion > 0) {
            LOGGER.warn("MacroRepository.json has format version {} (this SkySens knows {}); it will not be saved",
                    repository.version, MacroJson.CURRENT_VERSION);
        }
        if (repository.version < MacroJson.CURRENT_VERSION && raw != null) {
            // saved macros go through the same format upgrade as clipboard imports and templates
            final JsonObject root = new JsonObject();
            final JsonArray array = new JsonArray();
            raw.forEach(array::add);
            root.add("workflows", array);
            MacroFormatUpgrader.upgrade(root, repository.version);
            raw = root.getAsJsonArray("workflows").asList();
        }
        this.workflows = new ArrayList<>(MacroJson.parseWorkflows(raw));
        this.rebuildIndex();
        this.announceConflicts();
    }

    /** One chat line per keybind conflict, at most one per conflict every WARNING_THROTTLE_MS. Only while in a world. */
    private void announceConflicts() {
        if (Minecraft.getInstance().player == null) {
            return;
        }
        final long now = System.currentTimeMillis();
        for (NodeIssue issue : KeybindConflicts.compute(this.workflows)) {
            final Long last = this.lastConflictAnnounced.get(issue.message());
            if (last == null || now - last >= MacroConstants.WARNING_THROTTLE_MS) {
                this.lastConflictAnnounced.put(issue.message(), now);
                ClientUtil.sendPrefixed("§eMacros: " + issue.message());
            }
        }
    }

    private void rebuildIndex() {
        this.triggerIndex = TriggerIndex.build(this.workflows);
        this.validation = null;
        this.usesMayor = this.workflows.stream().anyMatch(wf -> wf.active && wf.nodes.stream().anyMatch(n -> usesMayor(n.params)));
    }

    /**
     * Whether node params need the election data: a mayor condition rule (an object with {@code "type": "mayor"}) or
     * a {@code {{ mayor }}} / {@code {{ minister }}} placeholder in any text. Used to fetch the data before the first
     * press, so the first evaluation isn't UNKNOWN.
     */
    private static boolean usesMayor(@Nullable JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return false;
        }
        if (element.isJsonObject()) {
            final JsonElement type = element.getAsJsonObject().get("type");
            if (type != null && type.isJsonPrimitive() && "mayor".equals(type.getAsString())) {
                return true;
            }
            return element.getAsJsonObject().entrySet().stream().anyMatch(entry -> usesMayor(entry.getValue()));
        }
        if (element.isJsonArray()) {
            return element.getAsJsonArray().asList().stream().anyMatch(MacroService::usesMayor);
        }
        if (element.getAsJsonPrimitive().isString()) {
            return PlaceholderRenderer.paths(element.getAsString()).stream().anyMatch(path -> path.equals("mayor")
                    || path.equals("minister") || path.startsWith("mayor.") || path.startsWith("minister."));
        }
        return false;
    }

    public int nodeCount() {
        return this.workflows.stream().mapToInt(wf -> wf.nodes.size()).sum();
    }

    public int unknownNodeCount() {
        return (int) this.workflows.stream().flatMap(wf -> wf.nodes.stream())
                .filter(node -> !NodeTypes.isKnown(node.type)).count();
    }

    /** All issues of a workflow from the last parse/commit (validation, overlaps, keybind conflicts). */
    public List<NodeIssue> issues(Workflow workflow) {
        return this.validation().issues(workflow);
    }

    public ValidationResult validation() {
        if (this.validation == null) {
            this.validation = GraphValidator.validate(this.workflows);
        }
        return this.validation;
    }

}
