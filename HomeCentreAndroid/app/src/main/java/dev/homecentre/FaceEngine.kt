package dev.homecentre

import android.content.res.AssetManager
import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN
import org.opencv.objdetect.FaceRecognizerSF

/** Construct lazily on the analysis worker. Only the model weights come from assets. */
internal class FaceEngine(assets: AssetManager) {
    init { check(OpenCVLoader.initLocal()) }

    private val detector = assets.model("face_detection_yunet_2023mar.onnx") { weights, config ->
        FaceDetectorYN.create("onnx", weights, config, Size(320.0, 320.0), 0.85f)
    }
    private val recognizer = assets.model("face_recognition_sface_2021dec.onnx") { weights, config ->
        FaceRecognizerSF.create("onnx", weights, config)
    }

    // Stream the large model directly into native memory without a second model-sized JVM array.
    private fun <T> AssetManager.model(name: String, create: (MatOfByte, MatOfByte) -> T): T {
        val weights = MatOfByte()
        val config = MatOfByte()
        try {
            open("faces/$name").use { stream ->
                val length = stream.available() // AssetInputStream reports the remaining asset length.
                weights.alloc(length)
                val buffer = ByteArray(64 * 1024)
                var offset = 0
                while (offset < length) {
                    val count = stream.read(buffer)
                    check(count > 0)
                    weights.put(offset, 0, buffer, 0, count)
                    offset += count
                }
            }
            return create(weights, config)
        } finally {
            weights.release()
            config.release()
        }
    }

    // The preview is mirrored by CameraX. Inference uses the unmirrored upright frame.
    @Synchronized fun analyse(bitmap: Bitmap, rotation: Int, scan: FaceScan): FaceResult {
        val rgba = Mat()
        val bgr = Mat()
        val faces = Mat()
        val aligned = Mat()
        val feature = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            when (rotation) {
                90 -> Core.rotate(bgr, bgr, Core.ROTATE_90_CLOCKWISE)
                180 -> Core.rotate(bgr, bgr, Core.ROTATE_180)
                270 -> Core.rotate(bgr, bgr, Core.ROTATE_90_COUNTERCLOCKWISE)
            }
            detector.setInputSize(bgr.size())
            detector.detect(bgr, faces)
            if (faces.empty()) return scan.reset(if (scan.automatic) "Scanning" else "Look at the front camera.")
            if (faces.rows() != 1) return scan.reset(if (scan.automatic) "Multiple faces" else "Only one person should be in view.")
            val box = FloatArray(4)
            faces.get(0, 0, box)
            val (x, y, width, height) = box
            // A person standing at the wall is usually farther away than at enrolment.
            val minimum = if (scan.automatic) 64f else minOf(bgr.cols(), bgr.rows()) * 0.20f
            if (width < minimum) return scan.reset(if (scan.automatic) "Move closer" else "Move a little closer.")
            if (x < 0 || y < 0 || x + width > bgr.cols() || y + height > bgr.rows())
                return scan.reset(if (scan.automatic) "Centre your face" else "Centre your whole face in the frame.")
            recognizer.alignCrop(bgr, faces, aligned)
            recognizer.feature(aligned, feature)
            val vector = FloatArray(FaceVector.SIZE)
            check(feature.total() == vector.size.toLong())
            feature.get(0, 0, vector)
            return scan.accept(FaceVector(vector))
        } finally {
            rgba.release()
            bgr.release()
            faces.release()
            aligned.release()
            feature.release()
        }
    }
}
