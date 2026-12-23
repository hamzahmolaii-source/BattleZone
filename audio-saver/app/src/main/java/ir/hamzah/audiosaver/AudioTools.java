package ir.hamzah.audiosaver;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.nio.ByteBuffer;

final class AudioTools {
    /** Copies the audio track of a video/audio file into a .m4a without re-encoding (no quality loss). */
    static void extract(File in, File out) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(in.getAbsolutePath());
            int idx = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    idx = i;
                    fmt = f;
                    break;
                }
            }
            if (idx < 0) throw new Exception("این فایل صدا ندارد.");
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            if (!"audio/mp4a-latm".equals(mime)) throw new Exception("قالب صدا (" + mime + ") برای استخراج پشتیبانی نمی‌شود.");
            MediaMuxer mx = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int t = mx.addTrack(fmt);
            mx.start();
            ex.selectTrack(idx);
            ByteBuffer buf = ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            while (true) {
                buf.clear();
                int n = ex.readSampleData(buf, 0);
                if (n < 0) break;
                bi.offset = 0;
                bi.size = n;
                bi.presentationTimeUs = ex.getSampleTime();
                bi.flags = (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                mx.writeSampleData(t, buf, bi);
                ex.advance();
            }
            mx.stop();
            mx.release();
        } finally {
            ex.release();
        }
    }
}
