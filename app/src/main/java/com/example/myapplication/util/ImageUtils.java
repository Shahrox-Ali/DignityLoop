package com.example.myapplication.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.exifinterface.media.ExifInterface;

import com.example.myapplication.R;
import com.example.myapplication.data.DonationDao;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Photos: compresses picked images for upload, and loads listing photos from the online
 * database with a memory + disk cache so each photo is downloaded once.
 */
public final class ImageUtils {

    private static final int THUMB_SIDE = 320;
    private static final int FULL_SIDE = 1080;

    private static final ExecutorService LOADER = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) (Runtime.getRuntime().maxMemory() / 1024 / 8)) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private ImageUtils() {}

    /** Reads a picked photo, fixes rotation and makes thumbnail + full-size JPEGs. Background thread. */
    public static DonationDao.Photo preparePhoto(Context context, Uri uri) throws IOException {
        Bitmap full = decodeScaled(context, uri, FULL_SIDE);
        if (full == null) throw new IOException("Couldn't read that photo");
        full = applyExifRotation(context, uri, full);
        Bitmap thumb = scaleDown(full, THUMB_SIDE);
        return new DonationDao.Photo(jpeg(thumb, 80), jpeg(full, 82));
    }

    public static Bitmap decode(byte[] bytes) {
        return bytes == null ? null : BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
    }

    /**
     * Shows a listing's photo. Uses the cache when possible, otherwise downloads it.
     *
     * @param version changes when the listing is edited (its updated_at), so a new photo is fetched
     */
    public static void loadDonationPhoto(ImageView view, long donationId, boolean hasImage,
                                         long version, boolean thumb) {
        if (!hasImage) {
            placeholder(view);
            view.setTag(R.id.image_key, null);
            return;
        }
        String key = donationId + "_" + version + (thumb ? "_t" : "_f");
        view.setTag(R.id.image_key, key);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            show(view, cached);
            return;
        }
        placeholder(view);
        Context app = view.getContext().getApplicationContext();
        LOADER.execute(() -> {
            Bitmap bmp = null;
            File file = new File(new File(app.getCacheDir(), "photos"), key + ".jpg");
            try {
                byte[] bytes = file.exists() ? Files.readAllBytes(file.toPath()) : null;
                if (bytes == null) {
                    bytes = new DonationDao().getPhoto(donationId, thumb);
                    if (bytes != null) writeQuietly(file, bytes);
                }
                bmp = decode(bytes);
            } catch (Exception ignored) {
                // Leave the placeholder; it will be retried next time the view is bound.
            }
            if (bmp == null) return;
            CACHE.put(key, bmp);
            Bitmap result = bmp;
            MAIN.post(() -> {
                if (key.equals(view.getTag(R.id.image_key))) show(view, result);
            });
        });
    }

    public static void showBitmap(ImageView view, Bitmap bmp) {
        show(view, bmp);
    }

    private static void show(ImageView view, Bitmap bmp) {
        view.setImageBitmap(bmp);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
    }

    private static void placeholder(ImageView view) {
        view.setImageResource(R.drawable.ic_image_placeholder);
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    }

    private static Bitmap decodeScaled(Context context, Uri uri, int maxSide) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide);
        Bitmap bmp;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, opts);
        }
        return bmp == null ? null : scaleDown(bmp, maxSide);
    }

    private static Bitmap scaleDown(Bitmap bmp, int maxSide) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (w <= maxSide && h <= maxSide) return bmp;
        float scale = (float) maxSide / Math.max(w, h);
        return Bitmap.createScaledBitmap(bmp, Math.round(w * scale), Math.round(h * scale), true);
    }

    private static Bitmap applyExifRotation(Context context, Uri uri, Bitmap bmp) {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) return bmp;
            int orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees;
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90: degrees = 90; break;
                case ExifInterface.ORIENTATION_ROTATE_180: degrees = 180; break;
                case ExifInterface.ORIENTATION_ROTATE_270: degrees = 270; break;
                default: return bmp;
            }
            Matrix m = new Matrix();
            m.postRotate(degrees);
            return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        } catch (IOException e) {
            return bmp;
        }
    }

    private static byte[] jpeg(Bitmap bmp, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out);
        return out.toByteArray();
    }

    private static void writeQuietly(File file, byte[] bytes) {
        File dir = file.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) return;
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(bytes);
        } catch (IOException ignored) {
            // cache only
        }
    }

    private static int sampleSize(int w, int h, int target) {
        int size = 1;
        while (w / (size * 2) >= target || h / (size * 2) >= target) size *= 2;
        return size;
    }
}
