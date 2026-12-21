package dev.ascii.engine;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import org.json.*;
import java.util.*;

public final class TouchControls extends View {
    public static final class Control {
        public String id,type;public float x,y,r,alpha,sensitivity;public int finger=-1;public float dx,dy;
        Control(String id,String type,float x,float y,float r,float alpha,float sensitivity){
            this.id=id;this.type=type;this.x=x;this.y=y;this.r=r;this.alpha=alpha;this.sensitivity=sensitivity;
        }
        JSONObject json()throws JSONException{return new JSONObject().put("id",id).put("type",type).put("x",x).put("y",y)
            .put("r",r).put("alpha",alpha).put("sensitivity",sensitivity);}
    }
    private final List<Control> controls=new ArrayList<>();private final SharedPreferences prefs;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public boolean editing;private Control selected;private float downX,downY;
    public TouchControls(Context c,String id){
        super(c);prefs=c.getSharedPreferences("controls-"+id,0);setWillNotDraw(false);
        try{
            JSONArray a=new JSONArray(prefs.getString("layout","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);
                controls.add(new Control(o.getString("id"),o.getString("type"),(float)o.getDouble("x"),(float)o.getDouble("y"),
                    (float)o.getDouble("r"),(float)o.getDouble("alpha"),(float)o.getDouble("sensitivity")));
            }
        }catch(JSONException ignored){controls.clear();}
    }
    public void add(String id,String type){
        if(find(id)!=null)throw new IllegalArgumentException("Имя уже используется");
        controls.add(new Control(id,type,.5f,.5f,.12f,.45f,1));save();
    }
    public List<Control> list(){return controls;}
    public Control find(String id){for(Control c:controls)if(c.id.equals(id))return c;return null;}
    public void remove(Control c){controls.remove(c);save();}
    public void save(){
        try{JSONArray a=new JSONArray();for(Control c:controls)a.put(c.json());prefs.edit().putString("layout",a.toString()).apply();invalidate();}
        catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    private float radius(Control c){return c.r*Math.min(getWidth(),getHeight());}
    private Control hit(float x,float y){
        for(int i=controls.size()-1;i>=0;i--){Control c=controls.get(i);
            if(Math.hypot(x-c.x*getWidth(),y-c.y*getHeight())<=radius(c))return c;
        }return null;
    }
    public void touch(int action,int id,float x,float y){
        if(action==MotionEvent.ACTION_CANCEL){for(Control c:controls){c.finger=-1;c.dx=c.dy=0;}invalidate();return;}
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
            Control c=hit(x,y);if(c!=null&&c.finger<0){c.finger=id;update(c,x,y);}
        }else for(Control c:controls)if(c.finger==id){
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){c.finger=-1;c.dx=c.dy=0;}
            else update(c,x,y);
        }invalidate();
    }
    private void update(Control c,float x,float y){
        float r=Math.max(1,radius(c)),dx=(x-c.x*getWidth())/r,dy=(y-c.y*getHeight())/r;
        float len=Math.max(1,(float)Math.hypot(dx,dy));c.dx=dx/len*c.sensitivity;c.dy=dy/len*c.sensitivity;
    }
    @Override protected void onDraw(Canvas canvas){
        for(Control c:controls){
            float x=c.x*getWidth(),y=c.y*getHeight(),r=radius(c);
            int alpha=Math.max(0,Math.min(255,(int)(255*c.alpha)));
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);paint.setColor(Color.argb(alpha,220,225,230));
            canvas.drawCircle(x,y,r,paint);
            if(c.finger>=0){paint.setStyle(Paint.Style.FILL);canvas.drawCircle(x+c.dx*r,y+c.dy*r,r*.23f,paint);}
            paint.setStyle(Paint.Style.FILL);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(Math.max(12,r*.3f));
            canvas.drawText(c.id,x,y-(paint.ascent()+paint.descent())/2,paint);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(!editing)return false;float x=e.getX(),y=e.getY();
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){selected=hit(x,y);downX=x;downY=y;return true;}
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&selected!=null){
            selected.x=Math.max(0,Math.min(1,selected.x+(x-downX)/Math.max(1,getWidth())));
            selected.y=Math.max(0,Math.min(1,selected.y+(y-downY)/Math.max(1,getHeight())));
            downX=x;downY=y;invalidate();return true;
        }
        if(e.getActionMasked()==MotionEvent.ACTION_UP){save();selected=null;}return true;
    }
}
