package at.nightwave.iptv;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** A single time window shared by the ruler and all visible channels. */
final class Timeline {
    static final long HALF=1800000L;
    private static final int[] TONES={0xff283532,0xff262627,0xff39312c,0xff29272e,0xff313336,0xff202724};
    private final MainActivity host;
    private final SimpleDateFormat hour=new SimpleDateFormat("HH:mm",Locale.GERMANY);
    private final SimpleDateFormat day=new SimpleDateFormat("EEE dd.MM.",Locale.GERMANY);
    private final Set<Strip> visible=new HashSet<>();
    private long now=System.currentTimeMillis(),origin;
    private Content.Program selection;
    final View ruler;
    final TextView summary;
    private int dp(int n){return Ui.dp(host,n);}
    static long window(long now,Content.Program p){
        long base=now/HALF*HALF;
        return p==null || p.start<base+HALF ? base : p.start/HALF*HALF;
    }
    private void update(Content.Program p){
        selection=p;now=System.currentTimeMillis();
        origin=window(now,p);
        String caption=p==null?"OK   Vorschau     ›   Programm":Guide.label(p.start,p.end,p.title);
        if(!caption.contentEquals(summary.getText())){
            summary.setText(caption);summary.setAlpha(.45f);
            summary.animate().alpha(1).setDuration(160).start();
        }
        ruler.invalidate();
        for(Strip strip:visible)strip.invalidate();
    }
    private int left(int width){return Math.min(dp(204),Math.round(width*.33f));}
    private float step(int width){return (float)width/Math.max(1,Math.min(5,width/dp(138)));}
    Timeline(MainActivity a){
        host=a;origin=window(now,null);
        summary=a.text("OK   Vorschau     ›   Programm",14,Ui.TEXT2,true);
        summary.setSingleLine();summary.setEllipsize(TextUtils.TruncateAt.END);
        summary.setPadding(dp(12),0,dp(8),0);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        ruler=new View(a){
            final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
            final Runnable tick=new Runnable(){
                public void run(){update(selection);postDelayed(this,30000);}
            };
            @Override protected void onAttachedToWindow(){super.onAttachedToWindow();post(tick);}
            @Override protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
            @Override protected void onDraw(Canvas c){
                int width=getWidth()-dp(20),start=left(width);
                float unit=step(width-start);
                paint.setTextSize(dp(13));paint.setFakeBoldText(true);paint.setColor(Ui.ACCENT);
                c.drawText(day.format(new Date(origin)),dp(12),dp(21),paint);
                paint.setFakeBoldText(false);
                for(int n=0;n<6 && start+n*unit<width-1;n++){
                    long time=origin+n*HALF;
                    paint.setColor(time<=now && now<time+HALF?Ui.ACCENT:Ui.TEXT2);
                    c.drawText(hour.format(new Date(time)),dp(17)+start+n*unit,dp(21),paint);
                }
            }
        };
    }
    final class Row extends LinearLayout {
        final Content item;
        final Strip strip;
        final LinearLayout channel;
        int cursor=-1;
        Row(Content i,boolean locked,boolean favorite){
            super(host);item=i;setOrientation(HORIZONTAL);setFocusable(true);
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            channel=host.horizontal();channel.setPadding(dp(6),0,dp(6),0);
            ImageView logo=new ImageView(host);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setBackground(Ui.round(host,0xffe8e8e8,8));logo.setPadding(dp(3),dp(3),dp(3),dp(3));
            if(!i.image.isEmpty()){
                channel.addView(logo,new LayoutParams(dp(40),dp(38)));
                Art.load(logo,i.image,dp(90),dp(76));
            }
            TextView title=host.text((locked?"🔒 ":"")+(favorite?"★ ":"")+i.title,14,Ui.TEXT,true);
            title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);title.setPadding(dp(6),0,0,0);
            channel.addView(title,new LayoutParams(0,-2,1));
            addView(channel,new LayoutParams(0,-1));
            strip=new Strip(this);addView(strip,new LayoutParams(0,-1,1));
            setOnFocusChangeListener((v,f)->{
                cursor=-1;highlight();
                Ui.animateFocus(channel,f,1.015f,dp(3));
                if(!f)update(null);
            });
            highlight();
        }
        @Override protected void onMeasure(int w,int h){
            channel.getLayoutParams().width=left(MeasureSpec.getSize(w));
            super.onMeasure(w,h);
        }
        private void highlight(){
            boolean focused=isFocused() && cursor<0;
            channel.setBackground(focused?Ui.stroke(host,0xff343434,11,2,Ui.ACCENT):Ui.round(host,Ui.SURFACE2,11));
            setContentDescription(item.title+(cursor>=0?", "+strip.entries.get(cursor).title:", OK für Vorschau, rechts zum Programm"));
            strip.invalidate();
        }
        void select(int n){
            cursor=n;highlight();
            update(n<0?null:strip.entries.get(n));
            strip.animate().cancel();strip.setAlpha(.74f);strip.animate().alpha(1).setDuration(150).start();
        }
        boolean leftKey(){
            if(cursor<0)return false;
            select(cursor-1);return true;
        }
        @Override public boolean onKeyDown(int code,KeyEvent e){
            if(code==KeyEvent.KEYCODE_DPAD_RIGHT){
                if(strip.entries.isEmpty()){
                    if(e.getRepeatCount()==0)host.showPrograms(item);
                }else if(cursor+1<strip.entries.size())select(cursor+1);
                return true;
            }
            if(code==KeyEvent.KEYCODE_GUIDE){if(e.getRepeatCount()==0)host.showPrograms(item);return true;}
            return super.onKeyDown(code,e);
        }
        @Override public boolean performClick(){
            if(cursor<0)return super.performClick();
            host.programInfo(item,strip.entries.get(cursor));return true;
        }
    }
    final class Strip extends View {
        final Row owner;
        final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<Content.Program> entries=new ArrayList<>();
        String hint="Programm wird geladen …";
        float tap;
        Strip(Row row){
            super(host);owner=row;setFocusable(false);
            setOnClickListener(v->{
                long time=origin+(long)(tap*HALF/step(getWidth()));
                for(Content.Program p:entries)if(p.current(time)){host.programInfo(owner.item,p);return;}
                host.showPrograms(owner.item);
            });
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){tap=e.getX();return super.onTouchEvent(e);}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();visible.add(this);}
        @Override protected void onDetachedFromWindow(){visible.remove(this);super.onDetachedFromWindow();}
        void setPrograms(List<Content.Program> list,String fallback){
            long time=System.currentTimeMillis();
            long selected=owner.cursor<0?-1:entries.get(owner.cursor).start;
            entries.clear();hint=fallback;
            int index=-1;
            for(Content.Program p:list)if(p.start>0 && p.end>time && p.end>p.start){
                if(p.start==selected)index=entries.size();
                entries.add(p);
            }
            if(selected!=-1)owner.select(index);
            invalidate();
        }
        private void label(Canvas c,String label,float x,float y,float max,int size,int color,boolean bold){
            if(max<dp(15))return;
            paint.setTextSize(dp(size));paint.setFakeBoldText(bold);paint.setColor(color);
            c.drawText(TextUtils.ellipsize(label,paint,max,TextUtils.TruncateAt.END).toString(),x,y,paint);
        }
        @Override protected void onDraw(Canvas c){
            float unit=step(getWidth()),pad=dp(5),r=dp(10);
            int h=getHeight();
            paint.setColor(0x66202020);c.drawRoundRect(pad,0,getWidth(),h,r,r,paint);
            boolean drawn=false;
            for(int n=0;n<entries.size();n++){
                Content.Program p=entries.get(n);
                float x=Math.max(0,(p.start-origin)*unit/HALF)+pad;
                float end=Math.min(getWidth(),(p.end-origin)*unit/HALF);
                if(owner.cursor==n && end>0)end=Math.max(end,x+dp(3));
                if(end<=x || x>=getWidth())continue;
                boolean focus=owner.cursor==n;
                paint.setColor(focus?Ui.ACCENT:TONES[Math.floorMod(owner.item.title.hashCode()+n,TONES.length)]);
                c.drawRoundRect(x,0,end,h,r,r,paint);drawn=true;
                float room=end-x-dp(18);
                String at=hour.format(new Date(p.start));
                label(c,at+(p.current(now)?"  ·  LIVE":""),x+dp(9),h*.36f,room,12,focus?Ui.ON_ACCENT:Ui.TEXT2,false);
                label(c,p.title,x+dp(9),h*.76f,room,15,focus?Ui.ON_ACCENT:Ui.TEXT,true);
                if(p.current(now) && end-x>dp(12)){
                    float progress=x+(end-x)*(now-p.start)/(p.end-p.start);
                    paint.setColor(focus?Ui.ON_ACCENT:Ui.ACCENT);
                    c.drawRoundRect(x+dp(6),h-dp(4),Math.max(x+dp(6),progress-dp(6)),h-dp(2),2,2,paint);
                }
            }
            if(!drawn)label(c,entries.isEmpty()?hint:"Keine Sendung in diesem Zeitraum",dp(15),h*.58f,getWidth()-dp(23),13,Ui.MUTED,false);
            float marker=(now-origin)*unit/HALF;
            if(marker>=0 && marker<getWidth()){
                paint.setColor(0xffffc38e);c.drawRect(marker,0,marker+dp(1),h,paint);
            }
        }
    }
}
