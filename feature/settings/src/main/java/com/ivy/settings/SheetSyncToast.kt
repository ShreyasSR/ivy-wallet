package com.ivy.settings

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.ivy.data.sheets.ChangeKind
import com.ivy.data.sheets.SheetChange
import com.ivy.ui.R

internal fun showSheetChange(context: Context, change: SheetChange) {
    val message = context.getString(
        when (change.kind) {
            ChangeKind.Added -> R.string.sheet_added
            ChangeKind.Updated -> R.string.sheet_updated
            ChangeKind.Removed -> R.string.sheet_removed
        },
        change.tab
    )
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
