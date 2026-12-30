package app.beverageinventory.ui.form

import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.semantics

/** Keeps a field out of autofill: a code that works once is no login to fill or to save. */
fun Modifier.notForAutofill(): Modifier = semantics { contentDataType = ContentDataType.None }
