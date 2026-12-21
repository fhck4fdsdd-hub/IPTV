package at.nightwave.iptv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Trace the app icon in its native 108-unit coordinate space. */
final class Intro extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path logo=new Path(),stroke=new Path();
    private final PathMeasure measure;
    private final boolean full;
    private final long start=SystemClock.uptimeMillis();
    private final boolean animated=ValueAnimator.areAnimatorsEnabled();
    private final Matrix sweep=new Matrix();
    private final Shader mint=new RadialGradient(35,51,67,0x8052d8af,0x0052d8af,Shader.TileMode.CLAMP);
    private final Shader violet=new RadialGradient(74,58,68,0x80a88cea,0x00a88cea,Shader.TileMode.CLAMP);
    private final Shader shine=new LinearGradient(25,43,83,65,
        new int[]{0xff65f6cb,0xffbcfff0,0xfff6faff,0xffc3c5ff,0xffbc91ff},
        new float[]{0,.35f,.52f,.74f,1},Shader.TileMode.CLAMP);
    private float scale;
    Intro(Context context,boolean full){
        super(context);
        this.full=full;
        setContentDescription(full?"NightWave":Labels.get(R.string.nw_loading));
        setClickable(full);
        if(full)setBackground(new Mist());
        logo.moveTo(27.5f,70.5f);logo.lineTo(27.5f,37.5f);logo.lineTo(51,70.5f);
        logo.lineTo(51,37.5f);logo.lineTo(65.75f,55);logo.lineTo(80.5f,37.5f);logo.lineTo(80.5f,70.5f);
        measure=new PathMeasure(logo,false);
        ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ink.setLetterSpacing(.19f);
    }
    long remaining(){return animated?Math.max(0,1150-(SystemClock.uptimeMillis()-start)):0;}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        scale=full?Math.min(w/245f,h/188f):Math.min(w,h)/82f;
    }
    static float pulse(long ms){
        return (float)(.5-.5*Math.cos(ms*(2*Math.PI/1440)));
    }
    @Override protected void onDraw(Canvas canvas){
        if(scale<=0)return;
        long ms=animated?SystemClock.uptimeMillis()-start:1150;
        float t=full?Math.min(1,ms/610f):1;
        float light=animated?pulse(ms):.68f;
        float drift=animated?(float)Math.sin(ms*(2*Math.PI/2880)):0;
        canvas.save();
        canvas.translate(getWidth()/2f,getHeight()/2f);
        canvas.scale(scale,scale);canvas.translate(-54,full?-63:-54);
        canvas.save();
        float zoom=(full?1.18f:1f)*(1+.045f*light);
        canvas.scale(zoom,zoom,54,54);
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(mint);ink.setAlpha((int)(48+(130+42*drift)*light));
        canvas.drawCircle(35,51,67,ink);
        ink.setShader(violet);ink.setAlpha((int)(48+(130-42*drift)*light));
        canvas.drawCircle(74,58,68,ink);
        Path path=logo;
        if(t<1){
            stroke.rewind();
            measure.getSegment(0,measure.getLength()*(1-(1-t)*(1-t)),stroke,true);
            path=stroke;
        }
        sweep.setTranslate(12*drift,0);shine.setLocalMatrix(sweep);
        ink.setStyle(Paint.Style.STROKE);ink.setShader(shine);
        ink.setStrokeWidth(18);ink.setAlpha((int)(4+12*light));canvas.drawPath(path,ink);
        ink.setStrokeWidth(13);ink.setAlpha((int)(10+24*light));canvas.drawPath(path,ink);
        ink.setStrokeWidth(9.5f);ink.setAlpha((int)(208+47*light));canvas.drawPath(path,ink);
        canvas.restore();
        if(full){
            float label=Math.max(0,Math.min(1,(ms-420)/440f));
            ink.setShader(null);ink.setStyle(Paint.Style.FILL);ink.setColor(0xffffffff);
            ink.setAlpha((int)(255*label));ink.setTextSize(10);
            canvas.drawText("NIGHTWAVE",54,103-5*label,ink);
        }
        canvas.restore();
        if(animated && isShown())postInvalidateDelayed(ms<1100?16:32);
    }
}
