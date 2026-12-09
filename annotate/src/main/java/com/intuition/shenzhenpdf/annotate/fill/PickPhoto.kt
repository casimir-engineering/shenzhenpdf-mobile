package com.intuition.shenzhenpdf.annotate.fill

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import com.intuition.shenzhenpdf.SzFilesPicker

/**
 * One photo: in SZ Files when it is installed and Settings say so (the input), else in Android's photo picker.
 * The answer is the photo's URI either way, readable once.
 */
internal class PickPhoto : ActivityResultContract<Boolean, Uri?>() {
    private val system = ActivityResultContracts.PickVisualMedia()

    override fun createIntent(context: Context, input: Boolean): Intent =
        (if (input) SzFilesPicker.photoIntent(context) else null)
            ?: system.createIntent(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        return intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
    }
}
