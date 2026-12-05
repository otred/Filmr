package com.filmr.tv.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class Addon(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val description: String = "",
    val transportUrl: String,
    val logo: String? = null,
    val resources: List<AddonResource> = emptyList(),
    val types: List<String> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
    val catalogs: List<AddonCatalog> = emptyList(),
    val enabled: Boolean = true
)

@Serializable
data class AddonResource(
    val name: String,
    val types: List<String> = emptyList(),
    val idPrefixes: List<String>? = null
)

@Serializable
data class AddonCatalog(
    val type: String,
    val id: String,
    val name: String,
    val extra: List<CatalogExtra> = emptyList()
)

@Serializable
data class CatalogExtra(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String> = emptyList()
)
