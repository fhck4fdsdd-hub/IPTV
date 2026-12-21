package at.nightwave.iptv;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
// Central design tokens and focus effects for the TV interface (dark theme, D-pad focus).
final class Ui {
    static final int BG=0xff000000, SURFACE=0xff151515, SURFACE2=0xff242424, SURFACE3=0xff383838, LOGO_TILE=0xff292929;
    static final int TEXT=0xfffafafa, TEXT2=0xffd5d5d5, MUTED=0xffadadad, SUBTLE=0xff727272;
    static final int ACCENT=0xfff2f2f2, ON_ACCENT=0xff101010, FOCUS_FILL=0xfffafafa, BADGE=0xd9121212;
    static final int ANIM_MS=180;
    private static final Interpolator EASE=new DecelerateInterpolator(1.5f);
    private Ui(){}
    static int dp(Context c,float v){return (int)(c.getResources().getDisplayMetrics().density*v+0.5f);}
    static GradientDrawable round(Context c,int fill,float radius){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(c,radius));return d;
    }
    static GradientDrawable stroke(Context c,int fill,float radius,float width,int color){
        GradientDrawable d=round(c,fill,radius);d.setStroke(dp(c,width),color);return d;
    }
    // Static ring + soft inner halo; no blur, so it is cheap to draw.
    static Drawable focusRing(Context c,float radius){
        int glow=(ACCENT&0x00ffffff)|0x59000000;
        return new LayerDrawable(new Drawable[]{stroke(c,0,radius,6,glow),stroke(c,0,radius,2.5f,ACCENT)});
    }
    static StateListDrawable focusForeground(Context c,float radius){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},focusRing(c,radius));
        s.addState(new int[]{},new ColorDrawable(0));
        return s;
    }
    // Buttons/pills: focused = light fill, selected = raised surface.
    private static Drawable highlight(Context c,float radius){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xffffffff,0xffd7d7d7});
        g.setCornerRadius(dp(c,radius));return g;
    }
    static StateListDrawable pill(Context c,int fill,float radius){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},fill==ACCENT?stroke(c,0xffaaaaaa,radius,2,0xffffffff):highlight(c,radius));
        s.addState(new int[]{android.R.attr.state_pressed},highlight(c,radius));
        s.addState(new int[]{android.R.attr.state_selected},round(c,SURFACE3,radius));
        s.addState(new int[]{},round(c,fill,radius));
        return s;
    }
    static StateListDrawable field(Context c,int fill,float radius){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},stroke(c,SURFACE3,radius,2,ACCENT));
        s.addState(new int[]{},round(c,fill,radius));
        return s;
    }
    static StateListDrawable row(Context c,float radius){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},stroke(c,SURFACE3,radius,2,ACCENT));
        s.addState(new int[]{android.R.attr.state_pressed},stroke(c,SURFACE3,radius,2,ACCENT));
        s.addState(new int[]{},round(c,SURFACE,radius));
        return s;
    }
    static ColorStateList textStates(int normal,int focused,int selected){
        return new ColorStateList(new int[][]{{android.R.attr.state_focused},{android.R.attr.state_pressed},{android.R.attr.state_selected},{}},
            new int[]{focused,focused,selected,normal});
    }
    // Only transform properties are animated (scale/Z): no layout pass, GPU friendly.
    static void animateFocus(View target,boolean focused,float scale,float lift){
        target.animate().cancel();
        target.animate().scaleX(focused?scale:1f).scaleY(focused?scale:1f).translationZ(focused?lift:0f)
            .setDuration(ANIM_MS).setInterpolator(EASE).start();
    }
    static void bindFocus(View focusable,View target,float scale,float lift){
        focusable.setOnFocusChangeListener((v,f)->animateFocus(target,f,scale,lift));
    }
}
