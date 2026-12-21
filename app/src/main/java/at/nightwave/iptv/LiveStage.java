package at.nightwave.iptv;

import android.graphics.Rect;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.Future;

/** The slot participates in normal layout. Video stays attached above it, including in fullscreen. */
final class LiveStage extends FrameLayout {
    private final MainActivity host;
    private final LinearLayout page, panel, split;
    private boolean wide;
    private boolean restoring;
    private final ScrollView list;
    final LinearLayout column;
    private final View slot;
    private final ImageView logo;
    private final TextView name, program;
    private final Rect bounds=new Rect();
    private Playback session;
    private View selected;
    private Future<?> guide;
    private final Map<Content,View> channels=new LinkedHashMap<>();

    LiveStage(MainActivity a,LinearLayout root,ScrollView scroll){
        super(a);
        host=a;page=root;list=scroll;
        column=a.vertical();column.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        addView(page);
        wide=getResources().getConfiguration().screenWidthDp>=600;
        split=wide?a.horizontal():a.vertical();
        split.setGravity(Gravity.TOP);
        root.addView(split,new LinearLayout.LayoutParams(-1,0,1));
        panel=a.vertical();
        panel.setVisibility(GONE);
        panel.setBackground(Ui.stroke(a,Ui.SURFACE,14,1,0xff4a4a4a));
        panel.setPadding(dp(3),dp(3),dp(3),dp(3));
        slot=new View(a){
            @Override protected void onMeasure(int w,int h){
                int width=MeasureSpec.getSize(w);
                int max=(int)(LiveStage.this.getMeasuredHeight()*(wide?.60f:.28f));
                setMeasuredDimension(width,Math.min(width*9/16,max>0?max:dp(180)));
            }
        };
        panel.addView(slot,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout info=a.horizontal();
        info.setPadding(dp(10),dp(7),dp(10),dp(7));
        logo=new ImageView(a);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        info.addView(logo,new LinearLayout.LayoutParams(dp(54),dp(36)));
        LinearLayout labels=a.vertical();labels.setPadding(dp(10),0,0,0);
        name=a.text("",16,Ui.TEXT,true);program=a.text("",13,Ui.ACCENT,false);
        for(TextView t:new TextView[]{name,program}){
            t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);labels.addView(t);
        }
        info.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        panel.addView(info);
        if(wide)program.setMaxLines(2);
        resize(wide);
    }
    boolean inFullscreen(){return active() && session.fullscreen();}
    boolean active(){return session!=null;}
    void resize(boolean landscape){
        restoring=true;
        wide=landscape;
        program.setSingleLine(!wide);
        program.setMaxLines(wide?2:1);
        split.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        split.removeAllViews();
        if(wide){
            split.addView(column,new LinearLayout.LayoutParams(0,-1,1));
            split.addView(panel,new LinearLayout.LayoutParams(0,-2,1.15f));
        }else{
            split.addView(panel,new LinearLayout.LayoutParams(-1,-2));
            split.addView(column,new LinearLayout.LayoutParams(-1,0,1));
        }
        if(active() && !session.fullscreen()){selected.requestFocus();keepVisible();}
        restoring=false;
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
        page.measure(w,h);
        if(session==null)return;
        if(session.fullscreen())session.measure(w,h);
        else session.measure(MeasureSpec.makeMeasureSpec(slot.getMeasuredWidth(),MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(slot.getMeasuredHeight(),MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        page.layout(0,0,r-l,b-t);
        if(session==null)return;
        if(session.fullscreen())session.layout(0,0,r-l,b-t);
        else{
            bounds.set(0,0,slot.getWidth(),slot.getHeight());
            offsetDescendantRectToMyCoords(slot,bounds);
            session.layout(bounds.left,bounds.top,bounds.right,bounds.bottom);
        }
    }
    private Runnable pendingTune;
    private void cancelTune(){
        if(pendingTune!=null)removeCallbacks(pendingTune);
        pendingTune=null;
    }
    void bind(View row,Content item){
        channels.put(item,row);
        View.OnFocusChangeListener animation=row.getOnFocusChangeListener();
        row.setOnFocusChangeListener((v,focused)->{
            if(animation!=null)animation.onFocusChange(v,focused);
            cancelTune();
            if(!focused || restoring || session==null || session.fullscreen() || item==session.item())return;
            // Do not prompt for PINs or open dozens of streams while scrolling through a list.
            if(host.locks.locked(item))return;
            pendingTune=()->{
                pendingTune=null;
                if(session!=null && !session.fullscreen() && row.isFocused() && row.isShown())choose(row,item);
            };
            postDelayed(pendingTune,220);
        });
        row.setOnClickListener(v->choose(v,item));
        row.setOnLongClickListener(v->{close();host.showDetail(item);return true;});
    }
    private void choose(View row,Content item){
        cancelTune();
        if(session!=null && item==session.item()){expand();return;}
        if(!Network.webUrl(item.url)){host.toast(Labels.get(R.string.nw_no_valid_stream_address));return;}
        host.locks.allow(item,()->{
            if(!row.isAttachedToWindow() || !isShown())return;
            if(session==null)begin(row,item);
            else session.tune(new ArrayList<>(channels.keySet()),item);
        },()->{});
    }
    private void begin(View row,Content item){
        host.hideKeyboard();
        selected=row;
        panel.setVisibility(VISIBLE);
        panel.setAlpha(0f);panel.animate().alpha(1f).setDuration(220).start();
        List<Content> queue=new ArrayList<>(channels.keySet());
        session=new Playback(host,queue,queue.indexOf(item),"",this::toggle);
        session.onChannelChanged=this::metadata;
        addView(session);
        session.fullscreen(false);
        session.start(-1,true);
        keepVisible();
        metadata(item);
    }
    private void metadata(Content item){
        if(guide!=null)guide.cancel(true);
        selected=channels.get(item);
        name.setText(item.title);program.setText(item.group);
        logo.setImageDrawable(null);
        Art.load(logo,item.image,dp(108),dp(72));
        Playback owner=session;
        guide=host.nowPlaying(item,title->{
            if(session==owner && session.item()==item && !title.isEmpty()){
                program.setText(title);
                session.programTitle(title);
            }
        });
    }
    private void keepVisible(){
        View row=selected;
        list.post(()->{
            if(selected!=row || session==null || session.fullscreen())return;
            row.requestRectangleOnScreen(new Rect(0,0,row.getWidth(),row.getHeight()),true);
        });
    }
    private void toggle(){if(session.fullscreen())back();else expand();}
    private void expand(){
        page.setVisibility(INVISIBLE);
        session.fullscreen(true);
        requestLayout();
    }
    boolean back(){
        if(session==null)return false;
        if(!session.fullscreen()){close();return true;}
        restoring=true;
        try{
            session.fullscreen(false);
            page.setVisibility(VISIBLE);
            selected.requestFocus();
        }finally{restoring=false;}
        requestLayout();keepVisible();
        return true;
    }
    void close(){
        cancelTune();
        if(session==null)return;
        if(guide!=null)guide.cancel(true);
        Playback old=session;
        session=null;selected=null;
        if(old.fullscreen())old.fullscreen(false);
        old.stop();removeView(old);
        panel.setVisibility(GONE);page.setVisibility(VISIBLE);
    }
}
