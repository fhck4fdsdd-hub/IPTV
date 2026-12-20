package at.nightwave.iptv;

import android.graphics.*;
import android.util.LruCache;
import android.widget.ImageView;
import java.util.concurrent.*;
import android.os.Handler;
import android.os.Looper;

final class Art {
    private static final ExecutorService worker=Executors.newFixedThreadPool(4);
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(24*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap b) { return b.getByteCount(); }
    };
    static void load(ImageView v,String url,int maxWidth,int maxHeight) {
        v.setTag(url); if(!Network.webUrl(url)) return;
        String key=url+"@"+maxWidth+"x"+maxHeight;
        Bitmap cached=cache.get(key);
        if(cached!=null) { v.setImageBitmap(cached); return; }
        worker.execute(()->{
            try {
                byte[] b=Network.bytes(url,8*1024*1024);
                BitmapFactory.Options o=new BitmapFactory.Options(); o.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(b,0,b.length,o); o.inSampleSize=1;
                while(o.outWidth/o.inSampleSize>maxWidth*2||o.outHeight/o.inSampleSize>maxHeight*2) o.inSampleSize*=2;
                o.inJustDecodeBounds=false;
                Bitmap img=BitmapFactory.decodeByteArray(b,0,b.length,o);
                if(img==null) return; cache.put(key,img);
                ui.post(()->{if(url.equals(v.getTag())) v.setImageBitmap(img);});
            } catch(Exception ignored) {}
        });
    }
}
