package com.avtojournal.input

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Распознавание текста на фото прямо на телефоне (Google ML Kit через сервисы Google Play).
 * Цифры читаются хорошо; русские слова — плохо, поэтому дальше разбираем в основном числа.
 */
object Ocr {
    suspend fun read(context: Context, uri: Uri): String? = runCatching {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it.text) }
                .addOnFailureListener { cont.resume(null) }
        }
    }.getOrNull()
}
