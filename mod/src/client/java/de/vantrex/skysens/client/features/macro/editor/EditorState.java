package de.vantrex.skysens.client.features.macro.editor;

import de.vantrex.skysens.client.features.macro.MacroService;
import de.vantrex.skysens.client.features.macro.analysis.GraphValidator;
import de.vantrex.skysens.client.features.macro.analysis.ValidationResult;
import de.vantrex.skysens.client.features.macro.editor.history.CommandHistory;
import de.vantrex.skysens.client.features.macro.engine.ExecutionLog;
import de.vantrex.skysens.client.features.macro.engine.ExecutionRecord;
import de.vantrex.skysens.client.features.macro.engine.GraphWalker;
import de.vantrex.skysens.client.features.macro.model.Connection;
import de.vantrex.skysens.client.features.macro.model.Workflow;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What the editor screen currently shows: the workflows, the selected one, the tab, the node selection and a pinned execution. */
public final class EditorState {

    public enum Tab { EDITOR, EXECUTIONS }

    /** How long the highlight of the last press takes to fade out. */
    public static final long HIGHLIGHT_FADE_MS = 15_000L;

    /** How long a toast ("Saved", "Connection would create a cycle") stays visible. */
    public static final long TOAST_MS = 2500L;

    private final List<Workflow> workflows;
    private @Nullable Workflow current;
    private Tab tab = Tab.EDITOR;
    private final Set<String> selectedNodes = new LinkedHashSet<>();
    private @Nullable ExecutionRecord pinned;
    private boolean viewportDirty;
    private boolean dirty;
    private @Nullable String detailsNode;
    private @Nullable Connection selectedWire;
    private String toast = "";
    private boolean toastError;
    private long toastTime;
    private final CommandHistory history = new CommandHistory(this);
    private int epoch;
    private int revision;
    private int validatedRevision = -1;
    private ValidationResult validation = ValidationResult.EMPTY;

    public EditorState() {
        // Own list (the workflow objects are shared): reordering, adding and deleting only reach MacroService on commit.
        this.workflows = new ArrayList<>(MacroService.getInstance().getWorkflows());
        this.current = this.workflows.isEmpty() ? null : this.workflows.get(0);
    }

    public List<Workflow> workflows() {
        return this.workflows;
    }

    public @Nullable Workflow current() {
        return this.current;
    }

    /** Switches the workflow (clears the node selection). Returns false if it already was the current one. */
    public boolean select(@Nullable Workflow workflow) {
        if (workflow == this.current) {
            return false;
        }
        this.current = workflow;
        this.selectedNodes.clear();
        this.selectedWire = null;
        this.detailsNode = null;
        return true;
    }

    /** Undo and redo stacks of this editor session. */
    public CommandHistory history() {
        return this.history;
    }

    /** Counts undo and redo steps; panels that cache node data rebuild when it changes. */
    public int epoch() {
        return this.epoch;
    }

    /** Called after an undo or redo: drops selections that no longer exist. */
    public void historyChanged() {
        this.revision++;
        this.epoch++;
        this.selectedWire = null;
        if (this.current == null) {
            this.selectedNodes.clear();
            this.detailsNode = null;
            return;
        }
        final Set<String> ids = new HashSet<>();
        this.current.nodes.forEach(n -> ids.add(n.id));
        this.selectedNodes.retainAll(ids);
        if (this.detailsNode != null && !ids.contains(this.detailsNode)) {
            this.detailsNode = null;
        }
    }

    /** Makes the workflow the shown one if it is not (undoing a step that belongs to another macro). */
    public void show(Workflow workflow) {
        if (workflow != this.current && this.workflows.contains(workflow)) {
            this.select(workflow);
        }
    }

    /** Whether the workflows were edited since the last save (the viewport alone is tracked by {@link #viewportDirty()}). */
    public boolean dirty() {
        return this.dirty;
    }

    /** Counts every edit and history step; cached analysis results are recomputed when it moves. */
    public int revision() {
        return this.revision;
    }

    /** The issues of the working copy, recomputed only after an edit or history step (never every frame). */
    public ValidationResult validation() {
        if (this.validatedRevision != this.revision) {
            this.validatedRevision = this.revision;
            this.validation = GraphValidator.validate(this.workflows);
        }
        return this.validation;
    }

    public void markDirty() {
        this.revision++;
        this.dirty = true;
    }

    public void clearDirty() {
        this.dirty = false;
    }

    /** Id of the node whose details panel is open, or null. */
    public @Nullable String detailsNode() {
        return this.detailsNode;
    }

    public void setDetailsNode(@Nullable String nodeId) {
        this.detailsNode = nodeId;
    }

    public @Nullable Connection selectedWire() {
        return this.selectedWire;
    }

    public void setSelectedWire(@Nullable Connection wire) {
        this.selectedWire = wire;
    }

    public void toast(String text, boolean error) {
        this.toast = text;
        this.toastError = error;
        this.toastTime = System.currentTimeMillis();
    }

    /** The current toast text, or an empty string once it has expired. */
    public String toastText() {
        return System.currentTimeMillis() - this.toastTime < TOAST_MS ? this.toast : "";
    }

    public boolean toastIsError() {
        return this.toastError;
    }

    public long toastAge() {
        return System.currentTimeMillis() - this.toastTime;
    }

    public Tab tab() {
        return this.tab;
    }

    public void setTab(Tab tab) {
        this.tab = tab;
    }

    public Set<String> selectedNodes() {
        return this.selectedNodes;
    }

    public @Nullable ExecutionRecord pinned() {
        return this.pinned;
    }

    public void setPinned(@Nullable ExecutionRecord record) {
        this.pinned = record;
    }

    public boolean viewportDirty() {
        return this.viewportDirty;
    }

    public void markViewportDirty() {
        this.viewportDirty = true;
    }

    public void clearViewportDirty() {
        this.viewportDirty = false;
    }

    /**
     * The "last run" highlight for a workflow: the pinned execution (full strength) or else the newest one, fading out
     * over {@link #HIGHLIGHT_FADE_MS}. The chosen path is green, other paths that ended in an action amber.
     */
    public Highlight highlightFor(Workflow workflow, long now) {
        ExecutionRecord record = this.pinned;
        float strength = 1f;
        if (record == null) {
            final List<ExecutionRecord> recent = ExecutionLog.getInstance().recent(1);
            if (recent.isEmpty()) {
                return Highlight.NONE;
            }
            record = recent.get(0);
            strength = 1f - (float) (now - record.time()) / HIGHLIGHT_FADE_MS;
            if (strength <= 0f) {
                return Highlight.NONE;
            }
        }
        final Highlight.Builder builder = Highlight.builder(strength);
        final GraphWalker.PathResult chosen = record.resolution().chosenPath();
        for (GraphWalker.PathResult path : record.resolution().paths()) {
            if (!path.ref().workflow().id.equals(workflow.id)) {
                continue;
            }
            final Highlight.Kind kind = path == chosen ? Highlight.Kind.CHOSEN
                    : path.end() == GraphWalker.End.ACTION ? Highlight.Kind.ALSO : null;
            if (kind != null) {
                addPath(builder, workflow, path, kind);
            }
        }
        return builder.build();
    }

    private static void addPath(Highlight.Builder builder, Workflow workflow, GraphWalker.PathResult path, Highlight.Kind kind) {
        final List<String> ids = path.nodePath();
        for (int i = 0; i < ids.size(); i++) {
            builder.node(ids.get(i), kind);
            if (i == 0) {
                continue;
            }
            final String port = portTaken(path, ids.get(i - 1));
            Connection match = null;
            for (Connection connection : workflow.connections) {
                if (ids.get(i - 1).equals(connection.from) && ids.get(i).equals(connection.to)
                        && (match == null || connection.port.equals(port))) {
                    match = connection;
                }
            }
            if (match != null) {
                builder.wire(match, kind);
            }
        }
    }

    /** The output port a logic node routed to, "main" for triggers. */
    private static String portTaken(GraphWalker.PathResult path, String nodeId) {
        for (GraphWalker.LogicStep step : path.steps()) {
            if (step.nodeId().equals(nodeId) && step.port() != null) {
                return step.port();
            }
        }
        return "main";
    }

}
