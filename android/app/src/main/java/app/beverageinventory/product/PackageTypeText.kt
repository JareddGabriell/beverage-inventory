package app.beverageinventory.product

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.beverageinventory.R
import app.beverageinventory.domain.PackageType

/** The name of a package type, as the manager picks it. */
@get:StringRes
internal val PackageType.label: Int
    get() = when (this) {
        PackageType.BOX -> R.string.package_type_box
        PackageType.BUNDLE -> R.string.package_type_bundle
        PackageType.CRATE -> R.string.package_type_crate
        PackageType.UNIT -> R.string.package_type_unit
    }

/** "Caixa com 12", or only "Unidade", which always holds 1. */
@Composable
internal fun packageText(type: PackageType, units: Int): String {
    val name = stringResource(type.label)
    return if (type == PackageType.UNIT) name else stringResource(R.string.product_package, name, units)
}
