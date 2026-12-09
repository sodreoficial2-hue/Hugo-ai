package br.drael.hugo.core

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream

object LeitorAnexo {
    fun ler(resolver: ContentResolver, uri: Uri): Anexo {
        val nome = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Anexo"
        val ext = nome.substringAfterLast('.', "").lowercase()
        val informado = resolver.getType(uri)?.substringBefore(';')?.lowercase()
        var mime = informado?.takeUnless { it == "application/octet-stream" }
            ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val bytes = if (mime.startsWith("image/") || ext in setOf("jpg","jpeg","png","webp","heic","heif")) {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { decoder,info,_ ->
                val size = info.size
                val scale = minOf(1.0, 2048.0 / maxOf(size.width,size.height))
                decoder.setTargetSize(maxOf(1,(size.width*scale).toInt()),maxOf(1,(size.height*scale).toInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            try {
                mime = "image/jpeg"
                ByteArrayOutputStream().use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG,90,output))
                    output.toByteArray()
                }
            } finally { bitmap.recycle() }
        } else {
            val input = resolver.openInputStream(uri) ?: throw java.io.FileNotFoundException()
            input.use { stream ->
                ByteArrayOutputStream().use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        require(output.size()+n <= 8*1024*1024) { "Arquivo maior que 8 MB." }
                        output.write(buf,0,n)
                    }
                    output.toByteArray()
                }
            }
        }
        require(bytes.isNotEmpty()) { "Arquivo vazio." }
        val encoded = Base64.encodeToString(bytes,Base64.NO_WRAP)
        val texto = when {
            mime.startsWith("image/") -> ""
            ext in setOf("docx","xlsx") || mime.contains("openxmlformats") -> TextoOffice.extrair(bytes)
            ext in setOf("doc","xls") || mime in setOf("application/msword","application/vnd.ms-excel") ->
                TextoOffice.legado(bytes, ext == "xls" || mime == "application/vnd.ms-excel")
            else -> ExtratorDocumento.extrair(nome,mime,encoded)
        }
        return Anexo(nome,mime,bytes.size.toLong(),encoded,texto)
    }
}
