package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

sealed class ShipDesignLoadError(message: String) : IllegalArgumentException(message) {
    data class UnsupportedFormat(
        val source: String,
        val designName: String,
        val actualVersion: Int,
        val supportedVersion: Int,
    ) : ShipDesignLoadError(
        "Unsupported ship design formatVersion=$actualVersion for '$designName' from $source. " +
            "Current supported version is $supportedVersion; re-author or re-export this design."
    )

    data class DecodeFailed(
        val source: String,
    ) : ShipDesignLoadError("Could not decode ship design from $source")

    data class MissingDesign(
        val source: String,
    ) : ShipDesignLoadError("Ship design was not found at $source")

    data class DuplicateSlotId(
        val source: String,
        val designName: String,
        val parentPlacedItemId: String,
        val itemDefinitionId: String,
        val slotId: String,
    ) : ShipDesignLoadError(
        "Ship design '$designName' from $source has duplicate slot id '$slotId' on " +
            "parent '$parentPlacedItemId' item definition '$itemDefinitionId'"
    )

    data class InvalidDesign(
        val source: String,
        val designName: String,
        val reason: String,
    ) : ShipDesignLoadError("Ship design '$designName' from $source is invalid: $reason")
}

fun Throwable.asShipDesignLoadError(
    source: String,
    designName: String = "Unknown",
): ShipDesignLoadError = when (this) {
    is ShipDesignLoadError -> this
    else -> ShipDesignLoadError.InvalidDesign(
        source = source,
        designName = designName,
        reason = message ?: "Unknown load error",
    )
}
