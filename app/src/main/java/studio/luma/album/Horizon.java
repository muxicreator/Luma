package studio.luma.album;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** A palette-aware lake at dusk. All geometry is recorded once per size. */
final class Horizon extends Drawable {
    private final int sky,light,rock;
    private final boolean compact;
    private final Picture scene=new Picture();

    Horizon(Screen host,boolean compact) {
        this.compact=compact;
        sky=host.canvasColor;
        light=host.sun;
        rock=host.ridge;
    }

    private static int blend(int a,int b,float t) {
        return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),
            Math.round(Color.green(a)*(1-t)+Color.green(b)*t),
            Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));
    }

    @Override protected void onBoundsChange(Rect bounds) {
        if(bounds.isEmpty())return;
        Canvas c=scene.beginRecording(bounds.width(),bounds.height());
        float scale=bounds.height()/240f;
        c.scale(scale,scale);
        float w=bounds.width()/scale,x=w*(compact?.555f:.66f),y=compact?105:88;
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setDither(true);
        Random random=new Random(48);
        int haze=blend(sky,light,compact?.18f:.36f);
        p.setShader(new LinearGradient(0,0,0,240,new int[]{sky,haze,sky},new float[]{0,.67f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,240,p);
        p.setShader(new RadialGradient(x,y,114,light&0xffffff|0x49000000,light&0xffffff,Shader.TileMode.CLAMP));
        c.drawCircle(x,y,114,p);
        p.setShader(new LinearGradient(x,y-31,x,y+31,light,blend(light,haze,.48f),Shader.TileMode.CLAMP));
        c.drawCircle(x,y,compact?32:30,p);
        p.setShader(null);

        for(int layer=0;layer<5;layer++) {
            float base=114+layer*12;
            float shore=149+layer*5;
            int color=blend(haze,rock,(.23f+layer*.155f)*(compact?.56f:1f));
            Path range=new Path();
            range.moveTo(0,shore);
            for(int j=0;j<=Math.ceil(w);j++) {
                double u=j*.028+layer*4.8;
                double noise=10*Math.sin(u)+4*Math.sin(u*2.45)+2*Math.cos(u*5)+Math.sin(u*10)+random.nextFloat()*2;
                double rise=Math.min(68,Math.abs(j-x)*(compact?.16:.23));
                float height=(float)Math.min(shore,base+noise-rise);
                range.lineTo(j,height);
            }
            range.lineTo(w,shore);
            range.close();
            p.setShader(new LinearGradient(0,base-30,0,shore,color,blend(color,haze,.48f),Shader.TileMode.CLAMP));
            c.drawPath(range,p);
            p.setShader(null);
            c.save();
            c.translate(0,shore);
            c.scale(1,-.46f);
            c.translate(0,-shore);
            p.setColor(color);
            p.setAlpha(58);
            c.drawPath(range,p);
            c.restore();
            p.setAlpha(255);
        }
        for(int n=0;n<210;n++) {
            float depth=random.nextFloat(),cy=164+depth*70;
            float cx=n%3==0?random.nextFloat()*w:x+(random.nextFloat()-.5f)*(28+depth*36);
            p.setColor(n%3==0?rock:light);
            p.setAlpha((int)((1-depth)*(n%3==0?46:174)));
            c.drawRect(cx,cy,cx+2+random.nextFloat()*13,cy+.4f+depth*.6f,p);
        }
        p.setColor(rock);
        p.setAlpha(compact?164:210);
        for(int j=0;j<3;j++) {
            float bx=x-82+j*17,by=y-35+(j==1?7:-4*j);
            Path bird=new Path();
            bird.moveTo(bx-6,by-2);
            bird.quadTo(bx-3,by-2,bx,by);
            bird.quadTo(bx+2,by-3,bx+6,by-4);
            bird.quadTo(bx+2,by-2,bx,by+2);
            bird.close();
            c.drawPath(bird,p);
        }
        if(!compact) {
            c.save();
            c.translate(w*.44f,184);
            Path sail=new Path();
            sail.moveTo(-9,-2); sail.lineTo(0,-22); sail.lineTo(0,-2); sail.close();
            sail.moveTo(1,-16); sail.lineTo(7,-2); sail.lineTo(1,-2); sail.close();
            sail.moveTo(-11,0); sail.lineTo(10,0); sail.lineTo(6,3); sail.lineTo(-8,3); sail.close();
            c.drawPath(sail,p);
            c.restore();
        }
        p.setAlpha(255);
        if(compact) {
            p.setShader(new LinearGradient(0,0,w,0,new int[]{sky,sky,sky&0xffffff,sky&0xffffff,sky},
                new float[]{0,.29f,.49f,.6f,.78f},Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,240,p);
        }
        p.setShader(new LinearGradient(0,compact?125:172,0,240,sky&0xffffff,sky,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,240,p);
        scene.endRecording();
    }

    @Override public void draw(Canvas canvas) { canvas.drawPicture(scene); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
}
