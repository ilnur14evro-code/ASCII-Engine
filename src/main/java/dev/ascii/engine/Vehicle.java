package dev.ascii.engine;

public final class Vehicle {
    public final int body;
    public double throttle,steer,brake,rest=.7,spring=180,damping=20,drive=40,grip=8;
    private final double[][] wheels={{-.65,.55},{.65,.55},{-.65,-.55},{.65,-.55}};
    public Vehicle(int id){body=id;}
    public void step(World world,Terrain terrain,boolean ground,double dt){
        World.Body b=world.get(body);double c=Math.cos(b.yaw),s=Math.sin(b.yaw);
        int contact=0;
        for(double[] wheel:wheels){
            double x=b.x+wheel[0]*c-wheel[1]*s,z=b.z+wheel[0]*s+wheel[1]*c;
            double floor=ground?terrain.surface(x,z):0;
            // Ход подвески отсчитывается от нижней точки тела: World.step не даёт телу опуститься ниже неё.
            double compression=rest-(b.y-CollisionShapes.vertical(b)-floor);
            if(compression>0){
                contact++;double force=Math.max(0,spring*compression-damping*b.vy);
                b.vy+=force/Math.max(.001,b.mass)*dt;
            }
        }
        if(contact>0){
            // Нос модели (+Z меша) в мире смотрит вдоль (-sin yaw, cos yaw), как в SceneBatch.
            double forward=-b.vx*s+b.vz*c;
            b.vx-=s*throttle*drive/Math.max(.001,b.mass)*dt;
            b.vz+=c*throttle*drive/Math.max(.001,b.mass)*dt;
            // steer>0 — поворот вправо.
            b.yaw-=steer*forward*.65*dt;
            // Боковое сцепление шин: гасим скорость поперёк корпуса, независимо от FPS.
            c=Math.cos(b.yaw);s=Math.sin(b.yaw);
            double side=(b.vx*c+b.vz*s)*(1-Math.exp(-Math.max(0,grip)*dt));
            b.vx-=c*side;b.vz-=s*side;
            double drag=Math.exp(-Math.max(0,brake)*7.2*dt-.18*dt);
            b.vx*=drag;b.vz*=drag;
        }
    }
}
