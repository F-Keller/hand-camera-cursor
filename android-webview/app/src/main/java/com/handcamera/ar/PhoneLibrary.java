package com.handcamera.ar;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Size;

import com.handcamera.ar.core.Library;
import com.handcamera.ar.core.World;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads the photos, videos and songs of the phone in the background. */
final class PhoneLibrary {
    private static final String TAG = "HandCameraLibrary";
    private static final int MAX_PHOTOS = 60;
    private static final int MAX_SONGS = 300;
    private static final int THUMBNAIL = 360;
    private static final int FULL = 1400;

    private static final class Item {
        Uri uri;
        String name;
        float aspect;
        boolean video;
        long added;
    }

    private final Context context;
    private final World world;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService photos = Executors.newSingleThreadExecutor();
    private volatile List<Item> items = new ArrayList<>();
    private volatile List<Uri> songs = new ArrayList<>();

    PhoneLibrary(Context context, World world) {
        this.context = context.getApplicationContext();
        this.world = world;
    }

    void close() {
        worker.shutdownNow();
        photos.shutdownNow();
    }

    Uri song(int index) {
        List<Uri> list = songs;
        return index >= 0 && index < list.size() ? list.get(index) : null;
    }

    private boolean allowed(String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean canSeePhotos() {
        if (Build.VERSION.SDK_INT < 33) return allowed(Manifest.permission.READ_EXTERNAL_STORAGE);
        return allowed(Manifest.permission.READ_MEDIA_IMAGES) || allowed(Manifest.permission.READ_MEDIA_VIDEO)
            || Build.VERSION.SDK_INT >= 34 && allowed(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
    }

    private boolean canHearSongs() {
        return allowed(Build.VERSION.SDK_INT < 33
            ? Manifest.permission.READ_EXTERNAL_STORAGE : Manifest.permission.READ_MEDIA_AUDIO);
    }

    void load() {
        worker.execute(() -> {
            boolean seePhotos = canSeePhotos();
            boolean hearSongs = canHearSongs();
            List<Item> found = new ArrayList<>();
            if (seePhotos) {
                query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, found);
                query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, found);
                found.sort((a, b) -> Long.compare(b.added, a.added));
                if (found.size() > MAX_PHOTOS) found = new ArrayList<>(found.subList(0, MAX_PHOTOS));
            }
            List<Uri> songUris = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<String> artists = new ArrayList<>();
            List<Integer> seconds = new ArrayList<>();
            if (hearSongs) querySongs(songUris, names, artists, seconds);

            int n = found.size();
            String[] photoNames = new String[n];
            float[] aspects = new float[n];
            boolean[] videos = new boolean[n];
            for (int i = 0; i < n; i++) {
                photoNames[i] = found.get(i).name;
                aspects[i] = found.get(i).aspect;
                videos[i] = found.get(i).video;
            }
            int[] lengths = new int[seconds.size()];
            for (int i = 0; i < lengths.length; i++) lengths[i] = seconds.get(i);
            String[] songNames = names.toArray(new String[0]);
            String[] songArtists = artists.toArray(new String[0]);
            Object[] thumbnails = new Object[n];
            items = found;
            songs = songUris;

            int photoState = seePhotos ? Library.READY : Library.NO_PERMISSION;
            int songState = hearSongs ? Library.READY : Library.NO_PERMISSION;
            for (int i = 0; i <= n; i++) {
                // Show the grid at once and fill it a few pictures at a time.
                if (i % 6 == 0 || i == n) {
                    Library ready = new Library(photoState, songState, photoNames, thumbnails.clone(), aspects.clone(), videos,
                        songNames, songArtists, lengths);
                    world.post(() -> world.onLibrary(ready));
                }
                if (Thread.currentThread().isInterrupted()) return;
                if (i == n) return;
                Bitmap small = thumbnail(found.get(i), THUMBNAIL);
                thumbnails[i] = small;
                // The recorded size ignores that the phone was held upright; the thumbnail does not.
                if (small != null) aspects[i] = (float) small.getHeight() / small.getWidth();
            }
        });
    }

    private void query(Uri collection, boolean video, List<Item> out) {
        String[] columns = {
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.DATE_ADDED,
        };
        try (Cursor c = context.getContentResolver().query(collection, columns, null, null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            while (c != null && c.moveToNext() && out.size() < MAX_PHOTOS * 2) {
                Item item = new Item();
                item.uri = ContentUris.withAppendedId(collection, c.getLong(0));
                item.name = c.getString(1) == null ? "" : c.getString(1);
                int width = c.getInt(2);
                int height = c.getInt(3);
                item.aspect = width > 0 && height > 0 ? (float) height / width : 0.75f;
                item.added = c.getLong(4);
                item.video = video;
                out.add(item);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot list " + collection, e);
        }
    }

    private void querySongs(List<Uri> uris, List<String> names, List<String> artists, List<Integer> seconds) {
        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] columns = {
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
        };
        try (Cursor c = context.getContentResolver().query(collection, columns,
            MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")) {
            while (c != null && c.moveToNext() && uris.size() < MAX_SONGS) {
                uris.add(ContentUris.withAppendedId(collection, c.getLong(0)));
                String title = c.getString(1);
                String artist = c.getString(2);
                names.add(title == null ? "Sem título" : title);
                artists.add(artist == null || artist.equals("<unknown>") ? "Artista desconhecido" : artist);
                seconds.add((int) (c.getLong(3) / 1000L));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot list songs", e);
        }
    }

    private Bitmap thumbnail(Item item, int size) {
        ContentResolver resolver = context.getContentResolver();
        try {
            if (Build.VERSION.SDK_INT >= 29) return resolver.loadThumbnail(item.uri, new Size(size, size), null);
            long id = ContentUris.parseId(item.uri);
            return item.video
                ? MediaStore.Video.Thumbnails.getThumbnail(resolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
                : MediaStore.Images.Thumbnails.getThumbnail(resolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Loads one picture as large as the headset can show. */
    void loadFull(int index) {
        List<Item> list = items;
        if (index < 0 || index >= list.size()) return;
        Item item = list.get(index);
        photos.execute(() -> {
            Bitmap full = item.video ? thumbnail(item, 1024) : decode(item.uri);
            if (full != null) world.post(() -> world.onPhoto(index, full));
        });
    }

    private Bitmap decode(Uri uri) {
        ContentResolver resolver = context.getContentResolver();
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
                    int side = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (side > FULL) {
                        float scale = (float) FULL / side;
                        decoder.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * scale)),
                            Math.max(1, Math.round(info.getSize().getHeight() * scale)));
                    }
                    // The interface is painted by the CPU, which cannot read bitmaps kept on the GPU.
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = resolver.openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / FULL);
            try (InputStream in = resolver.openInputStream(uri)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "cannot open photo", e);
            return null;
        }
    }
}
