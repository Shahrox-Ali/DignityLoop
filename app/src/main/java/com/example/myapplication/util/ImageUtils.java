package com.example.myapplication.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.exifinterface.media.ExifInterface;

import com.example.myapplication.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/** Copies picked photos into app storage (downscaled) and loads them efficiently. */
public final class ImageUtils {

    private static final int MAX_SIDE = 1080;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) (Runtime.getRuntime().maxMemory() / 1024 / 8)) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private ImageUtils() {}

    /** @return absolute path of the saved JPEG, or null on failure. */
    public static String saveToInternal(Context context, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE);
            Bitmap bmp;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            bmp = applyExifRotation(context, uri, bmp);

            File dir = new File(context.getFilesDir(), "donation_images");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File out = new File(dir, UUID.randomUUID() + ".jpg");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos);
            }
            return out.getAbsolutePath();
        } catch (IOException | SecurityException e) {
            return null;
        }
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

    public static void deleteImage(String path) {
        if (path == null) return;
        CACHE.remove(path);
        File f = new File(path);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** Loads a thumbnail into the view, falling back to a placeholder. */
    public static void load(ImageView view, String path, int targetPx) {
        if (path == null || path.isEmpty() || !new File(path).exists()) {
            view.setImageResource(R.drawable.ic_image_placeholder);
            view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            return;
        }
        String key = path + "@" + targetPx;
        Bitmap cached = CACHE.get(key);
        if (cached == null) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetPx);
            cached = BitmapFactory.decodeFile(path, opts);
            if (cached != null) CACHE.put(key, cached);
        }
        if (cached == null) {
            view.setImageResource(R.drawable.ic_image_placeholder);
            view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        } else {
            view.setImageBitmap(cached);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        }
    }

    private static int sampleSize(int w, int h, int target) {
        int size = 1;
        while (w / (size * 2) >= target || h / (size * 2) >= target) {
            size *= 2;
        }
        return size;
    }
}
