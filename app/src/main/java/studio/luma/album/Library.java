package studio.luma.album;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Size;
import java.io.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.*;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;

final class Library extends SQLiteOpenHelper {
    static class Item {
        Uri uri;
        String key, name, folder, month, day;
        long bytes, duration, taken;
        boolean video, hidden, favorite, screenshot;
        volatile Analysis analysis;
        volatile String labels, hash, caption = "", note = "";
        String corpus() {
            return (name+" "+folder+" "+month+" "+day+" "+(labels==null?"":labels)+" "+caption+" "+note)
                .toLowerCase(Locale.ROOT);
        }
        String time() {
            long seconds = duration / 1000;
            return String.format(Locale.ROOT, "%d:%02d", seconds/60, seconds%60);
        }
    }

    final Context app;
    final String[] names;
    Library(Context context) {
        super(context.getApplicationContext(), "album.db", null, 2);
        app = context.getApplicationContext();
        names = app.getResources().getStringArray(R.array.labels);
        setWriteAheadLoggingEnabled(true);
    }
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE items (id TEXT PRIMARY KEY, labels TEXT, hash TEXT, caption TEXT DEFAULT '', note TEXT DEFAULT '', hidden INTEGER DEFAULT 0, favorite INTEGER DEFAULT 0)");
        onUpgrade(db,1,2);
    }
    public void onUpgrade(SQLiteDatabase db,int from,int to) {
        if(from<2) db.execSQL("ALTER TABLE items ADD COLUMN analysis TEXT");
    }

    void save(Item i, String column, String value) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO items(id) VALUES(?)", new Object[]{i.key});
        ContentValues v = new ContentValues();
        v.put(column, value);
        db.update("items",v,"id=?",new String[]{i.key});
    }
    void setHidden(List<Item> copies,boolean hidden) {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            for (Item i : copies) save(i,"hidden",hidden?"1":"0");
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        for (Item i : copies) i.hidden=hidden;
    }
    List<Item> read(boolean photos, boolean movies) {
        List<Item> list = new ArrayList<>();
        if (photos) scan(list, false);
        if (movies) scan(list, true);
        list.sort(Comparator.comparingLong((Item i)->i.taken).reversed().thenComparing(i->i.name));
        Map<String,Item> current = new HashMap<>();
        for (Item i : list) current.put(i.key,i);
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id,labels,hash,caption,note,hidden,favorite,analysis FROM items",null)) {
            while (c.moveToNext()) {
                Item i = current.get(c.getString(0));
                if (i == null) continue;
                i.labels = c.getString(1);
                i.hash = c.getString(2);
                i.caption = c.getString(3);
                i.note = c.getString(4);
                i.hidden = c.getInt(5)!=0;
                i.favorite = c.getInt(6)!=0;
                i.analysis=Analysis.decode(c.getString(7));
            }
        }
        return list;
    }

    private void scan(List<Item> list, boolean video) {
        Uri source = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] columns = {"_id","_display_name","bucket_display_name","_size","datetaken","date_modified",video?"duration":"width"};
        SimpleDateFormat month = new SimpleDateFormat(app.getString(R.string.month_pattern),Locale.CHINA);
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT);
        try (Cursor c = app.getContentResolver().query(source,columns,"_size>0 AND is_pending=0",null,null)) {
            if (c==null) throw new IllegalStateException();
            while (c.moveToNext()) {
                Item i = new Item();
                i.uri = ContentUris.withAppendedId(source,c.getLong(0));
                i.video = video;
                i.name = c.isNull(1) ? "" : c.getString(1);
                i.folder = c.isNull(2) ? app.getString(R.string.other) : c.getString(2);
                i.bytes = c.getLong(3);
                i.taken = c.getLong(4)>0 ? c.getLong(4) : c.getLong(5)*1000;
                i.month = month.format(new Date(i.taken));
                i.day = day.format(new Date(i.taken));
                i.duration = video ? c.getLong(6) : 0;
                i.key = i.uri+"/"+i.bytes+"/"+c.getLong(5);
                String path = (i.name+" "+i.folder).toLowerCase(Locale.ROOT);
                i.screenshot = !video && (path.contains("screenshot") || path.contains("screen_shot") ||
                    path.contains(app.getString(R.string.screens)) || path.contains(app.getString(R.string.screen_alt)));
                list.add(i);
            }
        }
    }

    Bitmap thumb(Item item, int edge) throws IOException {
        ContentResolver resolver=app.getContentResolver();
        Size size=new Size(edge,edge);
        if(item.video)return resolver.loadThumbnail(item.uri,size,null);
        if(edge<640) {
            try {return resolver.loadThumbnail(item.uri,size,null);}
            catch(IOException | RuntimeException ignored) {
                // The provider's cached thumbnail can fail even for a readable original.
            }
        }
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,item.uri),
                (decoder,info,source)->{
                    Size s=info.getSize();
                    double scale=Math.min(1.0,(double)edge/Math.max(s.getWidth(),s.getHeight()));
                    decoder.setTargetSize(Math.max(1,(int)(scale*s.getWidth())),Math.max(1,(int)(scale*s.getHeight())));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
        } catch(IOException | RuntimeException error) {
            if(edge<640)throw error;
            return resolver.loadThumbnail(item.uri,size,null);
        }
    }

    List<Bitmap> frames(Item item, int edge) throws Exception {
        List<Bitmap> images = new ArrayList<>();
        if (item.video && item.duration>1000) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(app,item.uri);
                for (int pct : new int[]{15,50,85}) {
                    Bitmap b = r.getScaledFrameAtTime(item.duration*10*pct,
                        MediaMetadataRetriever.OPTION_CLOSEST,edge,edge);
                    if (b!=null) images.add(b);
                }
            } catch (RuntimeException ignored) {
                // A media provider may only expose the thumbnail.
            } finally { r.release(); }
        }
        if (images.isEmpty()) images.add(thumb(item,edge));
        return images;
    }

    static ImageLabeler model() {
        return ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.62f).build());
    }

    void classify(Item i, ImageLabeler model) throws Exception {
        Set<String> tags = new LinkedHashSet<>();
        for (Bitmap b : frames(i,384)) {
            List<ImageLabel> result = Tasks.await(model.process(InputImage.fromBitmap(b,0)),45,TimeUnit.SECONDS);
            for (ImageLabel label : result) {
                int n = label.getIndex();
                tags.add(n>=0 && n<names.length && !names[n].isEmpty() ? names[n] : label.getText());
            }
        }
        String value = String.join(" ",tags);
        save(i,"labels",value);
        i.labels = value;
    }

    void fingerprint(Item item) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long count = 0;
        try (InputStream in = app.getContentResolver().openInputStream(item.uri)) {
            byte[] buf = new byte[131072];
            int n;
            while ((n=in.read(buf))!=-1) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                digest.update(buf,0,n);
                count += n;
            }
        }
        if (count != item.bytes) throw new IOException();
        String hash = android.util.Base64.encodeToString(digest.digest(),android.util.Base64.NO_WRAP);
        save(item,"hash",hash);
        item.hash = hash;
    }
}
