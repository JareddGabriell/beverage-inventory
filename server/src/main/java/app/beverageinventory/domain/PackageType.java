package app.beverageinventory.domain;

/**
 * How a supplier sells a product (#118). The names are stored (V7) and sent to
 * and from the app, which has the same enum in its :core:domain.
 *
 * <p>LANDMINE: never rename a constant. An installed app cannot read a type it
 * does not know, so a new one needs a new payload version (offline-sync.md).
 */
public enum PackageType {
    /** Caixa. */
    BOX,
    /** Fardo. */
    BUNDLE,
    /** Engradado. */
    CRATE,
    /** Unidade: sold one by one, so it always holds one unit. */
    UNIT;

    /** Whether a package of this type can hold this many units. */
    public boolean holds(int units) {
        return this == UNIT ? units == 1 : units >= 1;
    }

    /** The type of a product that was written before the types, the same as in V7. */
    public static PackageType defaultFor(int unitsPerPackage) {
        return unitsPerPackage == 1 ? UNIT : BOX;
    }
}
