package app.beverageinventory.domain;

/**
 * Package arithmetic for stock and orders. Pure Java: no Quarkus, JPA or CDI,
 * so it is unit-tested, property-tested and mutation-tested in isolation.
 */
public final class PackageMath {

    private PackageMath() {
    }

    /**
     * Returns the smallest number of whole packages that holds at least
     * {@code units} units.
     *
     * @param units           units needed, zero or more
     * @param unitsPerPackage units in one package, one or more
     * @return whole packages, rounded up
     * @throws IllegalArgumentException if {@code units} is negative or
     *                                  {@code unitsPerPackage} is below one
     */
    public static int wholePackages(int units, int unitsPerPackage) {
        if (units < 0) {
            throw new IllegalArgumentException("units must not be negative");
        }
        if (unitsPerPackage < 1) {
            throw new IllegalArgumentException("unitsPerPackage must be at least 1");
        }
        return Math.ceilDiv(units, unitsPerPackage);
    }
}
