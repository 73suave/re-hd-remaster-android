package com.netherfiles.rehd;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** beta0.15.6: serve os logs rehd-*.txt da pasta do jogo pro
 *  compartilhar (ACTION_SEND_MULTIPLE) sem expor o resto. */
public final class LogsProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private File fileFor(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || !name.startsWith("rehd-")
                || !name.endsWith(".txt") || name.contains("..")) {
            throw new FileNotFoundException("log invalido");
        }
        File f = new File(MainActivity.GAME_DIR, name);
        if (!f.isFile()) throw new FileNotFoundException(name);
        return f;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        return ParcelFileDescriptor.open(fileFor(uri),
                ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri) { return "text/plain"; }
    @Override public Cursor query(Uri uri, String[] p, String s,
            String[] a, String o) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s,
            String[] a) { return 0; }
}
