package dev.ascii.engine;

import android.graphics.*;
import java.util.*;

public final class GlyphDensity {
    public static String measure(){
        Bitmap bitmap=Bitmap.createBitmap(32,64,Bitmap.Config_ARGB_8888);
        Canvas c=new Canvas(bitmap);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.MONOSPACE);p.setTextSize(44);p.setTextAlign(Paint.Align.CENTER);p.setColor(Color.WHITE);
        float baseline=32-(p.ascent()+p.descent())/2;
        double[] density=new double[127];int[] pixels=new int[32*64];
        for(int ch=32;ch<=126;ch++){
            bitmap.eraseColor(Color.TRANSPARENT);c.drawText(String.valueOf((char)ch),16,baseline,p);
            bitmap.getPixels(pixels,0,32,0,0,32,64);
            for(int pixel:pixels)density[ch]+=Color.alpha(pixel);
        }
        bitmap.recycle();double max=0;for(int ch=32;ch<=126;ch++)max=Math.max(max,density[ch]);
        StringBuilder ramp=new StringBuilder(" ");int previous=32;
        for(int step=1;step<=20;step++){
            double target=max*step/20;int best=-1;double distance=Double.POSITIVE_INFINITY;
            for(int ch=33;ch<=126;ch++){
                if(density[ch]<=density[previous])continue;
                double d=Math.abs(density[ch]-target);
                if(d<distance){distance=d;best=ch;}
            }
            if(best<0)break;ramp.append((char)best);previous=best;
        }
        return ramp.length()>1?ramp.toString():" .#@";
    }
}
