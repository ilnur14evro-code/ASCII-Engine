package dev.ascii.engine;

import android.content.Context;
import android.graphics.*;
import android.view.*;

public final class SceneEditor extends View {
    private final SceneDocument document;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public SceneDocument.Node selected;private float scale=10,dx,dz;
    public SceneEditor(Context c,SceneDocument d){super(c);document=d;setWillNotDraw(false);}
    private float sx(double x){return getWidth()/2+(float)x*scale;}
    private float sy(double z){return getHeight()/2+(float)z*scale;}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){scale=Math.max(2,Math.min(w,h)/24f);}
    @Override protected void onDraw(Canvas c){
        c.drawColor(0xff17191d);paint.setColor(0xff30343b);paint.setStrokeWidth(1);
        for(int i=-100;i<=100;i++){float x=sx(i),y=sy(i);if(x>=0&&x<=getWidth())c.drawLine(x,0,x,getHeight(),paint);
            if(y>=0&&y<=getHeight())c.drawLine(0,y,getWidth(),y,paint);}
        paint.setColor(0xff697482);c.drawLine(sx(0),0,sx(0),getHeight(),paint);c.drawLine(0,sy(0),getWidth(),sy(0),paint);
        for(SceneDocument.Node n:document.nodes){
            paint.setStyle(Paint.Style.FILL);paint.setColor(n.color);c.drawCircle(sx(n.x),sy(n.z),Math.max(3,(float)n.r*scale),paint);
            if(n==selected){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);paint.setColor(0xff79d4c2);
                c.drawCircle(sx(n.x),sy(n.z),Math.max(3,(float)n.r*scale)+3,paint);}
        }paint.setStyle(Paint.Style.FILL);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        float x=e.getX(),y=e.getY();
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
            selected=null;for(SceneDocument.Node n:document.nodes)
                if(Math.hypot(x-sx(n.x),y-sy(n.z))<=Math.max(12,n.r*scale))selected=n;
            if(selected!=null){dx=sx(selected.x)-x;dz=sy(selected.z)-y;}invalidate();return true;
        }
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&selected!=null){
            selected.x=(x+dx-getWidth()/2f)/scale;selected.z=(y+dz-getHeight()/2f)/scale;invalidate();
        }return true;
    }
}
