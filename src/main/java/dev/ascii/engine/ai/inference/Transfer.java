package dev.ascii.engine.ai.inference;
import java.io.*;
import java.net.*;
import java.util.regex.*;

final class Transfer {
    static URL url(String s)throws IOException{
        URL u=new URL(s);
        if(!"https".equals(u.getProtocol()) || u.getUserInfo()!=null || u.getHost().isEmpty()
            || u.getRef()!=null || s.contains("\\") || s.matches("(?s).*\\s.*"))
            throw new IOException("Требуется HTTPS без логина и пароля");
        return u;
    }
    static HttpURLConnection open(String source,long offset,String tag)throws IOException{
        URL current=url(source);
        for(int i=0;i<7;i++){
            HttpURLConnection c=(HttpURLConnection)current.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);c.setReadTimeout(25000);
            c.setRequestProperty("Accept-Encoding","identity");
            if(offset>0){
                c.setRequestProperty("Range","bytes="+offset+"-");
                if(!tag.isEmpty())c.setRequestProperty("If-Range",tag);
            }
            boolean keep=false;
            try{
                int code=c.getResponseCode();
                if(code==200||code==206){keep=true;return c;}
                String loc=c.getHeaderField("Location");
                if(loc==null || !(code==301||code==302||code==303||code==307||code==308))
                    throw new IOException("HTTP "+code);
                current=url(new URL(current,loc).toString());
            }finally{if(!keep)c.disconnect();}
        }
        throw new IOException("Слишком много перенаправлений");
    }
    static long total(String range,long offset,long length)throws IOException{
        Matcher m=Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(range==null?"":range);
        if(m.matches()){
            long start=Long.parseLong(m.group(1)),end=Long.parseLong(m.group(2)),size=Long.parseLong(m.group(3));
            if(start==offset && end>=start && end==size-1 && (length<0||length==size-start))return size;
        }
        throw new IOException("Неверный Content-Range");
    }
    static void verify(String expected,String actual)throws IOException{
        if(!expected.isEmpty()&&!expected.equalsIgnoreCase(actual))throw new IOException("SHA-256 не совпадает");
    }
}
