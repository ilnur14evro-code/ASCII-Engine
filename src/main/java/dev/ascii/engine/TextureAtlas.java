package dev.ascii.engine;

import android.graphics.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.Path;

public final class TextureAtlas {
    private static final int TILE=128,W=512,H=256;
    private final Bitmap atlas=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
    private int count;private byte[] pixels;
    public TextureAtlas(){atlas.eraseColor(Color.WHITE);}
    public int load(Path file)throws IOException{
        if(count>=8)throw new IOException("Лимит текстур");
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.toString(),o);
        if(o.outWidth<=0||o.outHeight<=0)throw new IOException("Неверная текстура");
        o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>512)o.inSampleSize*=2;
        o.inJustDecodeBounds=false;Bitmap image=BitmapFactory.decodeFile(file.toString(),o);
        if(image==null)throw new IOException("Не удалось открыть текстуру");
        int slot=count++,x=slot%4*TILE,y=slot/4*TILE;
        Canvas c=new Canvas(atlas);Paint p=new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(image,null,new Rect(x+2,y+2,x+TILE-2,y+TILE-2),p);image.recycle();
        int[] rgb=new int[W*H];atlas.getPixels(rgb,0,W,0,0,W,H);byte[] out=new byte[W*H*4];
        for(int i=0;i<rgb.length;i++){out[i*4]=(byte)(rgb[i]>>16);out[i*4+1]=(byte)(rgb[i]>>8);
            out[i*4+2]=(byte)rgb[i];out[i*4+3]=(byte)255;}
        pixels=out;return slot;
    }
    public byte[] pixels(){return pixels;}
}
