private fun detectRoleAndChampionFromName(
    fileName: String,
    championsByRole: Map<String, List<String>>
): Pair<String, String>? {

    val normalizedName = fileName
        .lowercase(Locale.US)
        .replace("'", "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

    for ((role, champions) in championsByRole) {

        for (champion in champions) {

            val token = champion
                .lowercase(Locale.US)
                .replace("'", "")
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()

            if (token.isEmpty()) continue

            val pattern = Regex(
                "(?<![a-z0-9])${Regex.escape(token)}(?![a-z0-9])"
            )

            if (pattern.containsMatchIn(normalizedName)) {
                return role to champion
            }
        }
    }

    return null
}
