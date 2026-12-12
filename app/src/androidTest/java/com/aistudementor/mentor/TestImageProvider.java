package com.aistudementor.mentor;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/** Test APK only. Java avoids depending on target APK Kotlin classes in the provider process. */
public class TestImageProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "unsupported".equals(uri.getLastPathSegment()) ? "application/pdf" : "image/jpeg"; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (!"r".equals(mode) || !Arrays.asList("valid", "corrupt", "oversize", "unsupported").contains(name)) throw new FileNotFoundException();
        File file = new File(getContext().getCacheDir(), "fixture-" + name + ".jpg");
        try {
            if ("valid".equals(name)) {
                Bitmap bitmap = Bitmap.createBitmap(3000, 2000, Bitmap.Config.RGB_565);
                try (FileOutputStream output = new FileOutputStream(file)) { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output); }
                finally { bitmap.recycle(); }
            } else if ("oversize".equals(name)) {
                try (RandomAccessFile output = new RandomAccessFile(file, "rw")) { output.setLength(10L * 1024 * 1024 + 1); }
            } else {
                try (FileOutputStream output = new FileOutputStream(file)) { output.write(new byte[]{1, 2, 3, 4}); }
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException error) { throw new FileNotFoundException(error.getMessage()); }
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
