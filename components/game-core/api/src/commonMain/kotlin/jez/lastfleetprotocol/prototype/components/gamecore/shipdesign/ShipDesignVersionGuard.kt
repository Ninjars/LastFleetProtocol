package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

fun ShipDesign.requireSupportedVersion(source: String): ShipDesign {
    if (formatVersion == ShipDesign.CURRENT_VERSION) return this

    throw ShipDesignLoadError.UnsupportedFormat(
        source = source,
        designName = name,
        actualVersion = formatVersion,
        supportedVersion = ShipDesign.CURRENT_VERSION,
    )
}

fun ShipDesign.requireValidForLoading(source: String): ShipDesign {
    requireSupportedVersion(source)

    val itemDefsById = itemDefinitions.associateBy { it.id }
    placedKeel?.let { placed ->
        val attrs = itemDefsById[placed.itemDefinitionId]?.attributes as? ItemAttributes.KeelAttributes
        attrs?.slots?.firstDuplicateId()?.let { duplicateSlotId ->
            throw ShipDesignLoadError.DuplicateSlotId(
                source = source,
                designName = name,
                parentPlacedItemId = placed.id,
                itemDefinitionId = placed.itemDefinitionId,
                slotId = duplicateSlotId,
            )
        }
    }

    placedHulls.forEach { placed ->
        val attrs = itemDefsById[placed.itemDefinitionId]?.attributes as? ItemAttributes.HullAttributes
        attrs?.slots?.firstDuplicateId()?.let { duplicateSlotId ->
            throw ShipDesignLoadError.DuplicateSlotId(
                source = source,
                designName = name,
                parentPlacedItemId = placed.id,
                itemDefinitionId = placed.itemDefinitionId,
                slotId = duplicateSlotId,
            )
        }
    }

    return this
}

internal fun List<SlotDefinition>.firstDuplicateId(): String? {
    val seen = mutableSetOf<String>()
    return firstOrNull { !seen.add(it.id) }?.id
}
