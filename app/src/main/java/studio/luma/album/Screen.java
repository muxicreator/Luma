package studio.luma.album;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.drawable.RippleDrawable;
import android.view.animation.PathInterpolator;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

abstract class Screen extends Activity {
    static final int WHITE=Color.WHITE, BOTH=-1, WRAP=-2;
    static final int[] STYLES={R.style.Theme,R.style.Iris,R.style.Noir};
    static final int[] NAMES={R.string.clay,R.string.iris,R.string.noir};
    static final PathInterpolator EASE=new PathInterpolator(.2f,0,.1f,1);
    int palette,canvasColor,ink,muted,accent,onAccent,surface,wash,tint,sun,ridge;

    void applyPalette(int index) {
        palette=index;
        setTheme(STYLES[index]);
        TypedArray t=obtainStyledAttributes(R.styleable.Palette);
        canvasColor=t.getColor(R.styleable.Palette_canvasColor,WHITE);
        ink=t.getColor(R.styleable.Palette_inkColor,Color.BLACK);
        muted=t.getColor(R.styleable.Palette_subtleInk,ink);
        accent=t.getColor(R.styleable.Palette_accentColor,ink);
        onAccent=t.getColor(R.styleable.Palette_onAccent,WHITE);
        surface=t.getColor(R.styleable.Palette_surfaceColor,WHITE);
        wash=t.getColor(R.styleable.Palette_washColor,surface);
        tint=t.getColor(R.styleable.Palette_tintColor,wash);
        sun=t.getColor(R.styleable.Palette_sunColor,accent);
        ridge=t.getColor(R.styleable.Palette_ridgeColor,ink);
        t.recycle();
        Window window=getWindow();
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(canvasColor));
        window.setNavigationBarColor(canvasColor);
        window.setStatusBarColor(canvasColor);
        int flags=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        View decor=window.getDecorView();
        decor.setSystemUiVisibility(index==2?decor.getSystemUiVisibility()&~flags:decor.getSystemUiVisibility()|flags);
    }

    void choosePalette(java.util.function.IntConsumer select) {
        LinearLayout panel=box(false);
        pad(panel,16,16);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(R.string.appearance).setView(panel).create();
        for(int j=0;j<STYLES.length;j++) {
            int index=j;
            LinearLayout row=box(true);
            shape(row,index==palette?tint:Color.TRANSPARENT,16);
            pad(row,16,12);
            TypedArray colors=obtainStyledAttributes(STYLES[j],R.styleable.Palette);
            for(int attr:new int[]{R.styleable.Palette_ridgeColor,R.styleable.Palette_sunColor,R.styleable.Palette_washColor}) {
                View sample=new View(this);
                shape(sample,colors.getColor(attr,ink),12);
                add(row,sample,20,20,0);
                gap(row,3);
            }
            colors.recycle();
            gap(row,12);
            add(row,text(s(NAMES[j]),16,ink,index==palette),0,WRAP,1);
            if(index==palette) row.addView(text("\u2713",20,accent,true));
            row.setSelected(index==palette);
            click(row,()->{dialog.dismiss();if(index!=palette)select.accept(index);});
            panel.addView(row);
        }
        dialog.show();
    }

    void click(View v,Runnable run) {
        v.setForeground(new RippleDrawable(ColorStateList.valueOf((ink&0xffffff)|0x20000000),null,
            new android.graphics.drawable.ColorDrawable(WHITE)));
        v.setOnClickListener(x->run.run());
        v.setFocusable(true);
    }

    void arrive(View v) {
        v.setAlpha(.42f);
        v.setTranslationY(dp(6));
        v.animate().translationY(0).alpha(1).setDuration(210).setInterpolator(EASE).start();
    }

    int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    String s(int id,Object... args) { return getString(id,args); }
    LinearLayout box(boolean horizontal) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (horizontal) v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    void pad(View v,int x,int y) { v.setPadding(dp(x),dp(y),dp(x),dp(y)); }
    void add(LinearLayout parent,View child,int w,int h,float weight) {
        parent.addView(child,new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h),weight));
    }
    void gap(LinearLayout v,int n) { add(v,new Space(this),n,n,0); }
    void shape(View v,int color,int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        v.setBackground(d);
        v.setClipToOutline(true);
    }
    TextView text(String str, int size, int color, boolean strong) {
        TextView v = new TextView(this);
        v.setText(str);
        v.setTextColor(color);
        v.setTextSize(size);
        v.setGravity(Gravity.CENTER_VERTICAL);
        if (strong) v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        v.setLineSpacing(0,1.06f);
        return v;
    }
    TextView action(String str, boolean primary, Runnable run) {
        TextView v=text(str,15,primary?onAccent:accent,true);
        shape(v,primary?accent:tint,16);
        pad(v,14,10);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(48));
        click(v,run);
        return v;
    }
    TextView title(LinearLayout v,String name) {
        gap(v,20);
        TextView label = text(name,17,ink,true);
        v.addView(label);
        gap(v,12);
        return label;
    }
    LinearLayout scroll(LinearLayout parent) {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        add(parent,scroll,BOTH,0,1);
        LinearLayout body = box(false);
        pad(body,20,10);
        scroll.addView(body);
        return body;
    }
    void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }

    View art() {
        View v = new View(this) {
            @Override protected void onDraw(Canvas c) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                float w=getWidth(),h=getHeight(),unit=Math.min(w/340f,h/280f);
                c.translate(w/2,h/2);
                c.scale(unit,unit);
                p.setColor(0xffdeeee3);
                c.drawCircle(0,0,132,p);
                for (int i=0;i<3;i++) {
                    c.save();
                    c.translate(i==0?-52:i==1?55:0,i==2?10:-9);
                    c.rotate(i==0?-16:i==1?16:-4);
                    p.setColor(0x120e483a);
                    c.drawRoundRect(-91,-104,91,114,16,16,p);
                    p.setColor(WHITE);
                    c.drawRoundRect(-90,-108,90,108,16,16,p);
                    Path clip = new Path();
                    clip.addRoundRect(new RectF(-81,-99,81,78),10,10,Path.Direction.CW);
                    c.clipPath(clip);
                    c.drawColor(i==0?0xfff2ad72:i==1?0xff90c1ba:0xffffe3af);
                    p.setColor(0xfff98953);
                    c.drawCircle(25,-48,28,p);
                    for (int j=0;j<3;j++) {
                        p.setColor(new int[]{0xff86b9a4,0xff40867b,0xff13584e}[j]);
                        Path hill=new Path();
                        hill.moveTo(-90,30*j);
                        hill.cubicTo(-30,-100+90*j,20,85-60*j,90,-30+j*40);
                        hill.lineTo(90,90); hill.lineTo(-90,90); hill.close();
                        c.drawPath(hill,p);
                    }
                    c.restore();
                }
                for (int i=0;i<2;i++) {
                    c.save();
                    c.translate(i==0?103:136,i==0?-88:-108);
                    if (i==1) c.scale(.48f,.48f);
                    Path star=new Path();
                    star.moveTo(0,-26);
                    for (int k=0;k<4;k++) {
                        star.quadTo(2,-2,24,0); star.lineTo(0,0); star.close();
                        p.setColor(accent); c.drawPath(star,p); c.rotate(90);
                    }
                    c.restore();
                }
            }
        };
        return v;
    }

    ImageView icon(int drawable,int color,int edge) {
        ImageView v=new ImageView(this);
        android.graphics.drawable.Drawable d=getDrawable(drawable).mutate();
        d.setTint(color);
        v.setImageDrawable(d);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setMinimumWidth(dp(edge));
        v.setMinimumHeight(dp(edge));
        return v;
    }

    ImageView button(int drawable,int label,int color,Runnable run) {
        ImageView v=icon(drawable,color,44);
        shape(v,Color.TRANSPARENT,22);
        v.setContentDescription(s(label));
        click(v,run);
        return v;
    }

    void tabs(LinearLayout parent,int[] ids,int current,java.util.function.IntConsumer choose) {
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        class TabRow extends LinearLayout {
            final Paint marker=new Paint(Paint.ANTI_ALIAS_FLAG);
            android.animation.ValueAnimator slide;
            float center;
            int selected=current;
            TabRow() {
                super(Screen.this);
                marker.setColor(accent);
            }
            float middle(int index) {
                View label=getChildAt(index);
                return (label.getLeft()+label.getRight())*.5f;
            }
            void move(int index) {
                float from=slide!=null && slide.isRunning()?center:middle(selected);
                if(slide!=null) slide.cancel();
                selected=index;
                slide=android.animation.ValueAnimator.ofFloat(from,middle(index));
                slide.setDuration(230);
                slide.setInterpolator(EASE);
                slide.addUpdateListener(a->{center=(float)a.getAnimatedValue();invalidate();});
                slide.start();
            }
            @Override protected void dispatchDraw(Canvas c) {
                super.dispatchDraw(c);
                float x=slide!=null && slide.isRunning()?center:middle(selected), y=getHeight()-dp(10);
                c.drawRoundRect(x-dp(9),y,x+dp(9),y+dp(3),dp(2),dp(2),marker);
            }
        }
        TabRow row=new TabRow();
        row.setPadding(dp(6),0,dp(6),0);
        scroll.addView(row);
        parent.addView(scroll);
        for(int n=0;n<ids.length;n++) {
            int index=n;
            TextView label=new TextView(this);
            label.setText(ids[n]);
            label.setTextSize(15);
            label.setGravity(Gravity.CENTER);
            label.setPadding(dp(14),0,dp(14),dp(10));
            label.setSingleLine();
            label.setSelected(n==current);
            label.setTextColor(n==current?accent:muted);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            shape(label,Color.TRANSPARENT,14);
            add(row,label,WRAP,52,0);
            click(label,()->{
                if(label.isSelected())return;
                for(int j=0;j<row.getChildCount();j++) {
                    TextView child=(TextView)row.getChildAt(j);
                    child.setSelected(child==label);
                    child.setTextColor(child==label?accent:muted);
                }
                row.move(index);
                scroll.smoothScrollTo(label.getLeft()-(scroll.getWidth()-label.getWidth())/2,0);
                choose.accept(index);
            });
            if(current==index) label.post(()->scroll.scrollTo(label.getRight()+dp(6)-scroll.getWidth(),0));
        }
    }
}
