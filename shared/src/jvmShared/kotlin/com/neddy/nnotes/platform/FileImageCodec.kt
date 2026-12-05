package com.neddy.nnotes.platform

import com.neddy.nnotes.core.pal.ImageCodec
import com.neddy.nnotes.core.pal.ImageSize

/** Reads image sizes via [ImageDecoder] (spec 01 §3).
 *  Inserted-image decoding goes through [ImageDecoder] (file-backed, on demand), not this codec. */
class FileImageCodec : ImageCodec {

    override fun probeFile(path: String): ImageSize? = ImageDecoder.probeFile(path)
}
