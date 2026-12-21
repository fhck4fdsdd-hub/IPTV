package at.nightwave.iptv;

import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.util.function.Consumer;

final class SideMenu extends FrameLayout {
    private final FrameLayout shade;
    private final ScrollView drawer;
    private final LiveStage stage;
    private final View active;
    private View previous;
    private boolean opened;
    private final int width;

    SideMenu(MainActivity a,LiveStage content,String current,Consumer<String> choose){
        super(a);
        stage=content;
        addView(content);
        shade=new FrameLayout(a);
        shade.setBackgroundColor(0x9c020610);
        shade.setOnClickListener(v->close());
        addView(shade);
        drawer=new ScrollView(a);
        drawer.setClickable(true);
        drawer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xff183c50,0xff131c35,0xff281c44}));
        drawer.setVerticalScrollBarEnabled(false);
        width=Math.min(dp(264),getResources().getDisplayMetrics().widthPixels*4/5);
        shade.addView(drawer,new LayoutParams(width,-1));
        LinearLayout stack=a.vertical();
        stack.setPadding(dp(18),dp(32),dp(18),dp(24));
        drawer.addView(stack);
        TextView heading=a.text("BIBLIOTHEK",12,Ui.ACCENT,true);
        heading.setLetterSpacing(.18f);heading.setPadding(dp(16),0,0,dp(22));
        stack.addView(heading);
        View selected=null;
        String[] names={"Start","Live-TV","Filme","Serien","Favoriten","Suche","Weiter ansehen","Aufnahmen","Profile","Mehr"};
        for(String name:names){
            boolean here=current.equals(name);
            TextView t=a.text(name.equals("Live-TV")?"Live TV":name,16,Ui.TEXT,true);
            t.setTextColor(Ui.textStates(Ui.TEXT,Ui.BG,Ui.ACCENT));
            t.setBackground(Ui.pill(a,0,14));t.setSelected(here);
            t.setPadding(dp(16),0,dp(12),0);
            t.setGravity(Gravity.CENTER_VERTICAL);t.setFocusable(true);
            t.setTag("nav:"+name);
            t.setOnClickListener(v->{
                if(close())postDelayed(()->{if(isAttachedToWindow() && !opened)choose.accept(name);},155);
            });
            a.add(stack,t,-1,48,5);
            if(here)selected=t;
        }
        active=selected==null?stack.getChildAt(1):selected;
        shade.setVisibility(GONE);
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    void open(){
        if(opened || stage.inFullscreen())return;
        previous=findFocus();opened=true;
        stage.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        shade.animate().cancel();drawer.animate().cancel();
        shade.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        shade.setVisibility(VISIBLE);shade.setAlpha(0);drawer.setTranslationX(-width);
        shade.animate().alpha(1).setDuration(160).start();
        drawer.animate().translationX(0).setDuration(190).start();
        active.requestFocus();
    }
    boolean close(){
        if(!opened)return false;
        opened=false;
        shade.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        stage.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        shade.animate().alpha(0).setDuration(150).withEndAction(()->shade.setVisibility(GONE)).start();
        drawer.animate().translationX(-width).setDuration(150).start();
        if(previous==null || !previous.requestFocus())stage.requestFocus();
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_DOWN && !stage.inFullscreen()){
            int key=event.getKeyCode();
            if(opened && key==KeyEvent.KEYCODE_DPAD_RIGHT)return close();
            if(key==KeyEvent.KEYCODE_MENU){if(!close())open();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_LEFT){
                if(opened)return true;
                View focus=findFocus();
                if(focus instanceof Timeline.Row && ((Timeline.Row)focus).leftKey())return true;
                if(focus instanceof EditText && ((EditText)focus).getSelectionStart()>0)return super.dispatchKeyEvent(event);
                // Keep horizontal poster and chip navigation until the left edge.
                if(focus!=null && focus.getParent() instanceof LinearLayout){
                    LinearLayout row=(LinearLayout)focus.getParent();
                    if(row.getOrientation()==LinearLayout.HORIZONTAL){
                        for(int n=row.indexOfChild(focus)-1;n>=0;n--)
                            if(row.getChildAt(n).isShown() && row.getChildAt(n).hasFocusable())return super.dispatchKeyEvent(event);
                    }
                }
                open();return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }
}
