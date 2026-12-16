package br.com.divestation.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Entrega ao aplicativo de câmera um arquivo temporário (na pasta de cache do app) para gravar a foto.
 * Só aceita nomes simples dentro de cache/camera: nada fora dessa pasta é acessível.
 */
public class CameraProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String nome = uri.getLastPathSegment();
        if (nome == null || !nome.matches("[A-Za-z0-9_.]+") || nome.contains("..")) {
            throw new FileNotFoundException("nome inválido");
        }
        File dir = new File(getContext().getCacheDir(), "camera");
        File arquivo = new File(dir, nome);
        return ParcelFileDescriptor.open(arquivo, ParcelFileDescriptor.parseMode(mode));
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
