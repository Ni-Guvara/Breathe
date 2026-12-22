package app.opal.feature.addapps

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
