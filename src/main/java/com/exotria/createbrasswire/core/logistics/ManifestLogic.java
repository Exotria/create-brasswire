package com.exotria.createbrasswire.core.logistics;

import com.exotria.createbrasswire.core.logistics.CompiledManifestData.ManifestRow;
import com.exotria.createbrasswire.core.logistics.StockNetworkSnapshot.StockQueryResult;
import com.exotria.createbrasswire.core.value.MatchSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Pure-Java breakdown tree editing ({@code Decompose [↳]} / {@code Pin [📌]} / {@code Compile})
 * and single-pass runtime evaluation for {@code Manifest / Recipe Chip}.
 */
public final class ManifestLogic {

    public static final int MAX_TREE_DEPTH = 4;
    public static final int MAX_TREE_NODES = 128;
    public static final int MAX_FEED_LENGTH = 1024;

    public record IngredientRequirement(MatchSpec spec, int count, List<String> tagCandidates) {
        public IngredientRequirement {
            spec = CompiledManifestData.normalizeIdentity(spec);
            count = Math.max(1, Math.min(CompiledManifestData.MAX_ROW_COUNT, count));
            tagCandidates = tagCandidates == null ? List.of() : List.copyOf(tagCandidates);
        }
    }

    public record RecipeStep(int outputCount, List<IngredientRequirement> ingredients) {
        public RecipeStep {
            outputCount = Math.max(1, outputCount);
            ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
        }
    }

    @FunctionalInterface
    public interface RecipeLookup {
        RecipeStep findRecipe(String itemId);
    }

    public record TreeNode(
            int nodeId,
            int depth,
            MatchSpec spec,
            int requiredCount,
            List<String> tagCandidates,
            boolean decomposed,
            List<TreeNode> children
    ) {
        public TreeNode {
            spec = CompiledManifestData.normalizeIdentity(spec);
            requiredCount = Math.max(1, Math.min(CompiledManifestData.MAX_ROW_COUNT, requiredCount));
            tagCandidates = tagCandidates == null ? List.of() : List.copyOf(tagCandidates);
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    public record RowStatus(
            MatchSpec spec,
            long inStock,
            int targetCount,
            boolean craftable,
            boolean crafting
    ) {
        public RowStatus {
            spec = CompiledManifestData.normalizeIdentity(spec);
            inStock = Math.max(0L, inStock);
            targetCount = Math.max(1, Math.min(CompiledManifestData.MAX_ROW_COUNT, targetCount));
        }

        public boolean isSatisfied() {
            return inStock >= targetCount;
        }

        public int missingCount() {
            return (int) Math.max(0L, Math.min(CompiledManifestData.MAX_ROW_COUNT, targetCount - inStock));
        }

        public double rowProgress() {
            return targetCount <= 0 ? 1.0 : Math.min(1.0, (double) inStock / targetCount);
        }
    }

    public record EvaluationResult(
            double progress,
            boolean complete,
            int completedRows,
            int totalRows,
            int missingTotalCount,
            MatchSpec firstMissing,
            String missingManifestString,
            String structuredFeed,
            List<RowStatus> rows
    ) {
        public static final EvaluationResult EMPTY = new EvaluationResult(
                0.0, false, 0, 0, 0, MatchSpec.EMPTY, "", "", List.of()
        );
    }

    private ManifestLogic() {}

    /** Ceil-scales an ingredient quantity by the number of recipe crafts needed for {@code parentRequired}. */
    public static int scaleIngredientCount(int parentRequired, int recipeOutputCount, int ingredientCount) {
        int out = Math.max(1, recipeOutputCount);
        int req = Math.max(1, parentRequired);
        int ing = Math.max(1, ingredientCount);
        long crafts = ((long) req + out - 1L) / out;
        long total = crafts * ing;
        return (int) Math.max(1L, Math.min(CompiledManifestData.MAX_ROW_COUNT, total));
    }

    /** Creates depth-0 immutable {@link TreeNode} roots from a list of manifest rows. */
    public static List<TreeNode> createRootsFromRows(
            List<ManifestRow> rows,
            Function<String, List<String>> tagCandidateResolver
    ) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<TreeNode> roots = new ArrayList<>(Math.min(rows.size(), CompiledManifestData.MAX_ROWS));
        int nextId = 1;
        for (ManifestRow row : rows) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            if (roots.size() >= CompiledManifestData.MAX_ROWS) {
                break;
            }
            List<String> candidates = row.spec().isTag() && tagCandidateResolver != null
                    ? safeCandidates(tagCandidateResolver.apply(row.spec().id()))
                    : List.of();
            roots.add(new TreeNode(nextId++, 0, row.spec(), row.targetCount(), candidates, false, List.of()));
        }
        return List.copyOf(roots);
    }

    /** Appends a single new depth-0 root row to an existing immutable tree. */
    public static List<TreeNode> appendRoot(
            List<TreeNode> roots,
            MatchSpec spec,
            int count,
            List<String> tagCandidates
    ) {
        MatchSpec clean = CompiledManifestData.normalizeIdentity(spec);
        if (clean.isEmpty()) {
            return roots == null ? List.of() : roots;
        }
        List<TreeNode> base = roots == null ? List.of() : roots;
        if (countTotalNodes(base) >= MAX_TREE_NODES) {
            return base;
        }
        int nextId = maxNodeId(base) + 1;
        List<TreeNode> updated = new ArrayList<>(base.size() + 1);
        updated.addAll(base);
        updated.add(new TreeNode(
                nextId,
                0,
                clean,
                Math.max(1, Math.min(CompiledManifestData.MAX_ROW_COUNT, count)),
                safeCandidates(tagCandidates),
                false,
                List.of()
        ));
        return List.copyOf(updated);
    }

    /** Removes a depth-0 root node by {@code nodeId}. */
    public static List<TreeNode> removeRoot(List<TreeNode> roots, int targetNodeId) {
        if (roots == null || roots.isEmpty()) {
            return List.of();
        }
        List<TreeNode> updated = new ArrayList<>(roots.size());
        for (TreeNode root : roots) {
            if (root.nodeId() != targetNodeId) {
                updated.add(root);
            }
        }
        return List.copyOf(updated);
    }

    /** Pre-order DFS returning only currently visible rows (children of decomposed nodes). */
    public static List<TreeNode> flattenVisible(List<TreeNode> roots) {
        if (roots == null || roots.isEmpty()) {
            return List.of();
        }
        List<TreeNode> out = new ArrayList<>();
        for (TreeNode root : roots) {
            collectVisible(root, out);
        }
        return List.copyOf(out);
    }

    private static void collectVisible(TreeNode node, List<TreeNode> out) {
        out.add(node);
        if (node.decomposed() && !node.children().isEmpty()) {
            for (TreeNode child : node.children()) {
                collectVisible(child, out);
            }
        }
    }

    /**
     * Toggles decomposition on {@code targetNodeId}: collapses if already decomposed, otherwise
     * expands 1 recipe level using {@code recipeLookup} (strictly honoring {@link #MAX_TREE_DEPTH}
     * and {@link #MAX_TREE_NODES}).
     */
    public static List<TreeNode> decomposeOrCollapse(
            List<TreeNode> roots,
            int targetNodeId,
            RecipeLookup recipeLookup
    ) {
        if (roots == null || roots.isEmpty()) {
            return List.of();
        }
        int totalNodes = countTotalNodes(roots);
        int[] nextIdHolder = new int[]{maxNodeId(roots) + 1};
        int[] budgetHolder = new int[]{Math.max(0, MAX_TREE_NODES - totalNodes)};
        List<TreeNode> updated = new ArrayList<>(roots.size());
        for (TreeNode root : roots) {
            updated.add(toggleNode(root, targetNodeId, recipeLookup, nextIdHolder, budgetHolder));
        }
        return List.copyOf(updated);
    }

    private static TreeNode toggleNode(
            TreeNode node,
            int targetNodeId,
            RecipeLookup recipeLookup,
            int[] nextId,
            int[] budget
    ) {
        if (node.nodeId() == targetNodeId) {
            if (node.decomposed()) {
                return new TreeNode(node.nodeId(), node.depth(), node.spec(), node.requiredCount(),
                        node.tagCandidates(), false, List.of());
            }
            if (recipeLookup == null || node.depth() >= MAX_TREE_DEPTH || budget[0] <= 0) {
                return node;
            }
            String lookupItemId = node.spec().isTag()
                    ? (node.tagCandidates().isEmpty() ? "" : node.tagCandidates().get(0))
                    : node.spec().id();
            if (lookupItemId.isEmpty()) {
                return node;
            }
            RecipeStep step = recipeLookup.findRecipe(lookupItemId);
            if (step == null || step.ingredients().isEmpty()) {
                return node;
            }
            int addCount = Math.min(step.ingredients().size(), budget[0]);
            List<TreeNode> children = new ArrayList<>(addCount);
            for (int i = 0; i < addCount; i++) {
                IngredientRequirement ing = step.ingredients().get(i);
                int scaled = scaleIngredientCount(node.requiredCount(), step.outputCount(), ing.count());
                children.add(new TreeNode(
                        nextId[0]++,
                        node.depth() + 1,
                        ing.spec(),
                        scaled,
                        ing.tagCandidates(),
                        false,
                        List.of()
                ));
                budget[0]--;
            }
            return new TreeNode(node.nodeId(), node.depth(), node.spec(), node.requiredCount(),
                    node.tagCandidates(), !children.isEmpty(), children);
        }
        if (node.children().isEmpty()) {
            return node;
        }
        List<TreeNode> newChildren = new ArrayList<>(node.children().size());
        boolean changed = false;
        for (TreeNode child : node.children()) {
            TreeNode updatedChild = toggleNode(child, targetNodeId, recipeLookup, nextId, budget);
            if (updatedChild != child) {
                changed = true;
            }
            newChildren.add(updatedChild);
        }
        return changed
                ? new TreeNode(node.nodeId(), node.depth(), node.spec(), node.requiredCount(),
                node.tagCandidates(), node.decomposed(), newChildren)
                : node;
    }

    /**
     * Pins a {@code #tag} node to an explicit item ID, or cycles through its {@code tagCandidates}
     * when {@code explicitItemId} is {@code null}. Clears expanded children since the pinned item's
     * recipe may differ.
     */
    public static List<TreeNode> pinTagNode(
            List<TreeNode> roots,
            int targetNodeId,
            String explicitItemId
    ) {
        if (roots == null || roots.isEmpty()) {
            return List.of();
        }
        List<TreeNode> updated = new ArrayList<>(roots.size());
        for (TreeNode root : roots) {
            updated.add(pinRecursive(root, targetNodeId, explicitItemId));
        }
        return List.copyOf(updated);
    }

    private static TreeNode pinRecursive(TreeNode node, int targetNodeId, String explicitItemId) {
        if (node.nodeId() == targetNodeId) {
            MatchSpec nextSpec = node.spec();
            if (explicitItemId != null && !explicitItemId.isBlank()) {
                nextSpec = MatchSpec.ofItem(explicitItemId.trim());
            } else if (!node.tagCandidates().isEmpty()) {
                List<String> cands = node.tagCandidates();
                if (node.spec().isTag()) {
                    nextSpec = MatchSpec.ofItem(cands.get(0));
                } else {
                    int idx = -1;
                    for (int i = 0; i < cands.size(); i++) {
                        if (cands.get(i).equalsIgnoreCase(node.spec().id())) {
                            idx = i;
                            break;
                        }
                    }
                    nextSpec = MatchSpec.ofItem(cands.get((idx + 1) % cands.size()));
                }
            } else {
                return node;
            }
            return new TreeNode(node.nodeId(), node.depth(), nextSpec, node.requiredCount(),
                    node.tagCandidates(), false, List.of());
        }
        if (node.children().isEmpty()) {
            return node;
        }
        List<TreeNode> newChildren = new ArrayList<>(node.children().size());
        boolean changed = false;
        for (TreeNode child : node.children()) {
            TreeNode updatedChild = pinRecursive(child, targetNodeId, explicitItemId);
            if (updatedChild != child) {
                changed = true;
            }
            newChildren.add(updatedChild);
        }
        return changed
                ? new TreeNode(node.nodeId(), node.depth(), node.spec(), node.requiredCount(),
                node.tagCandidates(), node.decomposed(), newChildren)
                : node;
    }

    /** Freezes only active leaf nodes of the breakdown tree into a flat immutable {@link CompiledManifestData}. */
    public static CompiledManifestData compileTree(String title, List<TreeNode> roots) {
        if (roots == null || roots.isEmpty()) {
            return CompiledManifestData.compile(title, List.of());
        }
        List<ManifestRow> leaves = new ArrayList<>();
        for (TreeNode root : roots) {
            collectLeaves(root, leaves);
        }
        return CompiledManifestData.compile(title, leaves);
    }

    private static void collectLeaves(TreeNode node, List<ManifestRow> out) {
        if (!node.decomposed() || node.children().isEmpty()) {
            out.add(new ManifestRow(node.spec(), node.requiredCount()));
            return;
        }
        for (TreeNode child : node.children()) {
            collectLeaves(child, out);
        }
    }

    /**
     * Evaluates a compiled manifest against {@code snapshot} in a single pass with zero
     * {@code RecipeManager} access.
     */
    public static EvaluationResult evaluateCompiled(
            CompiledManifestData manifest,
            StockNetworkSnapshot snapshot
    ) {
        if (manifest == null || manifest.isEmpty()) {
            return EvaluationResult.EMPTY;
        }
        StockNetworkSnapshot safeSnap = snapshot != null ? snapshot : StockNetworkSnapshot.OFFLINE;
        List<ManifestRow> manifestRows = manifest.rows();
        List<StockQueryResult> results = safeSnap.evaluateManifestSinglePass(manifest.specs());

        List<RowStatus> statuses = new ArrayList<>(manifestRows.size());
        long weightedHave = 0L;
        long weightedTotal = 0L;
        int completedRows = 0;
        long missingTotal = 0L;
        MatchSpec firstMissing = MatchSpec.EMPTY;
        StringBuilder missingManifest = new StringBuilder();
        int missingEntries = 0;
        StringBuilder feed = new StringBuilder();

        for (int i = 0; i < manifestRows.size(); i++) {
            ManifestRow row = manifestRows.get(i);
            StockQueryResult qr = i < results.size() ? results.get(i) : StockQueryResult.EMPTY;
            RowStatus status = new RowStatus(row.spec(), qr.inStock(), row.targetCount(), qr.craftable(), qr.crafting());
            statuses.add(status);

            weightedTotal += row.targetCount();
            weightedHave += Math.min(qr.inStock(), row.targetCount());

            if (status.isSatisfied()) {
                completedRows++;
            } else {
                int miss = status.missingCount();
                missingTotal += miss;
                if (firstMissing.isEmpty()) {
                    firstMissing = row.spec().isTag()
                            ? MatchSpec.ofTag(row.spec().id(), miss)
                            : MatchSpec.ofItem(row.spec().id(), miss);
                }
                if (missingEntries < CreateBridgeLogic.MAX_MANIFEST_ENTRIES) {
                    String prefix = row.spec().isTag() ? "#" : "";
                    String seg = prefix + row.spec().id() + "=" + Math.min(miss, CreateBridgeLogic.MAX_REQUEST_COUNT);
                    int needed = (missingEntries > 0 ? 1 : 0) + seg.length();
                    if (missingManifest.length() + needed <= MAX_FEED_LENGTH) {
                        if (missingEntries > 0) {
                            missingManifest.append(';');
                        }
                        missingManifest.append(seg);
                        missingEntries++;
                    }
                }
            }

            String line = (row.spec().isTag() ? "#" : "") + row.spec().id()
                    + "|" + qr.inStock()
                    + "|" + row.targetCount()
                    + "|" + (qr.craftable() ? "1" : "0")
                    + "|" + (qr.crafting() ? "1" : "0");
            int lineCost = (feed.length() > 0 ? 1 : 0) + line.length();
            if (feed.length() + lineCost <= MAX_FEED_LENGTH) {
                if (feed.length() > 0) {
                    feed.append('\n');
                }
                feed.append(line);
            }
        }

        double progress = weightedTotal <= 0L ? 0.0 : Math.min(1.0, (double) weightedHave / weightedTotal);
        boolean complete = !statuses.isEmpty() && completedRows == statuses.size();
        int clampedMissingTotal = (int) Math.min(Integer.MAX_VALUE, missingTotal);

        return new EvaluationResult(
                progress,
                complete,
                completedRows,
                statuses.size(),
                clampedMissingTotal,
                firstMissing,
                missingManifest.toString(),
                feed.toString(),
                List.copyOf(statuses)
        );
    }

    /** Parses the newline-separated {@code <spec>|<inStock>|<target>|<craftable>|<crafting>} wire format. */
    public static List<RowStatus> parseStructuredFeed(String feed) {
        if (feed == null || feed.isBlank()) {
            return List.of();
        }
        String[] lines = feed.split("\r?\n");
        List<RowStatus> out = new ArrayList<>(Math.min(lines.length, CompiledManifestData.MAX_ROWS));
        for (String line : lines) {
            if (out.size() >= CompiledManifestData.MAX_ROWS) {
                break;
            }
            if (line == null || line.isBlank()) {
                continue;
            }
            String[] parts = line.split("\\|");
            if (parts.length < 3) {
                continue;
            }
            MatchSpec spec = MatchSpec.parse(parts[0].trim());
            if (spec.isEmpty()) {
                continue;
            }
            long inStock = parseLongSafe(parts[1].trim(), 0L);
            int target = (int) Math.max(1L, Math.min(CompiledManifestData.MAX_ROW_COUNT, parseLongSafe(parts[2].trim(), 1L)));
            boolean craftable = parts.length >= 4 && "1".equals(parts[3].trim());
            boolean crafting = parts.length >= 5 && "1".equals(parts[4].trim());
            out.add(new RowStatus(spec, inStock, target, craftable, crafting));
        }
        return List.copyOf(out);
    }

    private static long parseLongSafe(String raw, long fallback) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int countTotalNodes(List<TreeNode> nodes) {
        int total = 0;
        for (TreeNode n : nodes) {
            total += 1 + countTotalNodes(n.children());
        }
        return total;
    }

    private static int maxNodeId(List<TreeNode> nodes) {
        int max = 0;
        for (TreeNode n : nodes) {
            if (n.nodeId() > max) {
                max = n.nodeId();
            }
            int childMax = maxNodeId(n.children());
            if (childMax > max) {
                max = childMax;
            }
        }
        return max;
    }

    private static List<String> safeCandidates(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> clean = new ArrayList<>(Math.min(raw.size(), 16));
        for (String id : raw) {
            if (clean.size() >= 16) {
                break;
            }
            String s = Objects.requireNonNullElse(id, "").trim();
            if (!s.isEmpty() && !clean.contains(s)) {
                clean.add(s);
            }
        }
        return clean.isEmpty() ? List.of() : List.copyOf(clean);
    }
}
