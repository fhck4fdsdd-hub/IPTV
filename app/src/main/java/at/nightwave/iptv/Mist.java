package at.nightwave.iptv;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Translucent ribbons on black. Rebuild only when the window changes size. */
final class Mist extends Drawable {
    private final Path[] paths=new Path[4];
    private final Paint[] paints=new Paint[4];
    private final float[] widths={.35f,.24f,.16f,.10f,.055f,.025f};
    @Override protected void onBoundsChange(Rect bounds){
        if(!bounds.isEmpty())prepare(bounds.width(),bounds.height());
    }
    private void prepare(float w,float h){
        Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setStyle(Paint.Style.STROKE);
        Path curve=new Path();
        int[] tones={0x0052d8af,0x00a88cea,0x00367282,0x006a466d};
        float[] heights={.14f,.95f,.38f,.76f},drifts={.16f,-.19f,-.23f,.22f};
        for(int i=0;i<paths.length;i++){
            int tone=tones[i];
            float y=heights[i],drift=drifts[i];
            curve.reset();curve.moveTo(-.2f*w,(y+drift)*h);
            curve.cubicTo(.25f*w,(y-2*drift)*h,.55f*w,(y+2*drift)*h,1.2f*w,(y-drift)*h);
            ink.setShader(new LinearGradient(0,0,w,0,new int[]{tone|0x08000000,tone|0x02000000,tone|0x09000000},
                new float[]{0,.47f,1},Shader.TileMode.CLAMP));
            paints[i]=new Paint(ink);paths[i]=new Path(curve);
        }
    }
    @Override public void draw(Canvas c){
        if(getBounds().isEmpty())return;
        c.drawColor(Color.BLACK);
        ribbons(c,getBounds().height());
    }
    void ribbons(Canvas canvas,float h){
        for(int i=0;i<paths.length;i++)for(int j=i<2?0:2;j<widths.length;j++){
            paints[i].setStrokeWidth(widths[j]*h);canvas.drawPath(paths[i],paints[i]);
        }
    }
    @Override public int getOpacity(){return PixelFormat.OPAQUE;}
    @Override public void setAlpha(int alpha){}
    @Override public void setColorFilter(ColorFilter filter){}
}
