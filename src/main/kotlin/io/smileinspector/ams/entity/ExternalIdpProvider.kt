package io.smileinspector.ams.entity

enum class ExternalIdpProvider {
    COGNITO,
    KEYCLOAK,
    ;

    companion object {
        fun parse(value: String?): ExternalIdpProvider =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: COGNITO
    }
}
