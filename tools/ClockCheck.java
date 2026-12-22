package dev.ascii.engine;
public class ClockCheck {
    public static void main(String[] args) {
        for(int fps:new int[]{15,30,60,90,120}) {
            long last=0;
            double a=0,h=1.0/60,y=0,v=0;
            int ticks=0;
            for(int i=1;i<=fps*10;i++){
                long now=Math.round(1e9*i/fps);
                a+=FrameClock.delta(now-last);last=now;
                int count=0;
                while(FrameClock.ready(a,h)&&count++<8){
                    v-=9.81*h;y+=v*h;a-=h;ticks++;
                }
            }
            System.out.println(fps+" "+ticks+" "+y);
            if(ticks!=600||Math.abs(y+491.3175)>1e-8)throw new AssertionError();
        }
    }
}
