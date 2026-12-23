package app.opal.feature.addapps

import app.opal.core.data.InstalledApp
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import app.opal.core.model.canRedirect

internal fun matchesApp(query: String, label: String, packageName: String): Boolean {
    val trimmedQuery = query.trim()
    if (trimmedQuery.isEmpty()) return true
    return label.contains(trimmedQuery, ignoreCase = true) ||
        packageName.contains(trimmedQuery, ignoreCase = true)
}

internal fun toggleSelection(selected: List<String>, pkg: String): List<String> {
    return if (pkg in selected) {
        selected.filterNot { it == pkg }.distinct()
    } else {
        (selected + pkg).distinct()
    }
}

internal fun pendingPackages(
    selected: List<String>,
    installed: Set<String>,
    managed: Set<String>
): List<String> {
    return selected.asSequence()
        .filter { it in installed && it !in managed }
        .distinct()
        .toList()
}

// Keep the same model for review, cycle detection and the final batch. Searches only affect visibility.
internal fun pendingApps(
    selected: List<String>,
    installed: Map<String, InstalledApp>,
    managed: Set<String>,
    drafts: Map<String, Prelude>,
    mode: FrictionMode
): List<ManagedApp> = pendingPackages(selected, installed.keys, managed).map { pkg ->
    ManagedApp(pkg, installed.getValue(pkg).label, friction = mode, prelude = drafts[pkg] ?: Prelude())
}

internal fun redirectChoices(
    source: String,
    installed: List<InstalledApp>,
    graph: List<ManagedApp>
): List<InstalledApp> = installed.filter { canRedirect(source, it.packageName, graph) }

// Deselection only changes membership. A dormant A → B must not rejoin after B → A was added.
internal fun canRestoreDraft(
    pkg: String,
    draft: Prelude?,
    installed: Set<String>,
    graph: List<ManagedApp>
): Boolean = draft == null || draft.mode != PreludeMode.REDIRECT ||
    (draft.target in installed && canRedirect(pkg, draft.target, graph))
