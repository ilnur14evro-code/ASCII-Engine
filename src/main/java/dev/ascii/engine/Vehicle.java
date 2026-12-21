package dev.ascii.engine;

public final class Vehicle {
    public final int body;
    public double throttle,steer,brake,rest=.7,spring=180,damping=20,drive=40;
    private final double[][] wheels={{-.65,.55},{.65,.55},{-.65,-.55},{.65,-.55}};
    public Vehicle(int id){body=id;}
    public void step(World world,Terrain terrain,boolean ground){
        World.Body b=world.get(body);double c=Math.cos(b.yaw),s=Math.sin(b.yaw);
        int contact=0;
        for(double[] wheel:wheels){
            double x=b.x+wheel[0]*c-wheel[1]*s,z=b.z+wheel[0]*s+wheel[1]*c;
            double floor=ground?terrain.height((int)Math.floor(x),(int)Math.floor(z)):0;
            double compression=rest-(b.y-floor-.15);
            if(compression>0){
                contact++;double force=Math.max(0,spring*compression-damping*b.vy);
                b.vy+=force/Math.max(.001,b.mass)/60;
            }
        }
        if(contact>0){
            double forward=b.vx*s+b.vz*c;
            b.vx+=s*throttle*drive/Math.max(.001,b.mass)/60;
            b.vz+=c*throttle*drive/Math.max(.001,b.mass)/60;
            b.yaw+=steer*forward*.65/60;
            double drag=Math.max(0,1-Math.max(0,brake)*.12-.003);
            b.vx*=drag;b.vz*=drag;
        }
    }
}
