package com.aistudementor.mentor.ui

import android.content.Context
import com.aistudementor.R
import com.aistudementor.mentor.AppLanguage
import com.google.android.material.dialog.MaterialAlertDialogBuilder

fun showLanguagePicker(context: Context) {
    val names = arrayOf(context.getString(R.string.language_english), context.getString(R.string.language_vietnamese))
    val selected = AppLanguage.supported.indexOf(AppLanguage.current(context)).coerceAtLeast(0)
    MaterialAlertDialogBuilder(context)
        .setTitle(R.string.choose_language)
        .setSingleChoiceItems(names, selected) { dialog, index ->
            dialog.dismiss()
            AppLanguage.select(context, AppLanguage.supported[index])
        }
        .setNegativeButton(R.string.cancel, null)
        .show()
}
