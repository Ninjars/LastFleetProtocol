package jez.lastfleetprotocol.prototype.components.gamecore.shipdesign

fun ShipDesign.requireSupportedVersion(source: String): ShipDesign {
    if (formatVersion == ShipDesign.CURRENT_VERSION) return this

    throw IllegalArgumentException(
        "Unsupported ship design formatVersion=$formatVersion for '$name' from $source. " +
            "Current supported version is ${ShipDesign.CURRENT_VERSION}; re-author or re-export this design."
    )
}
