#version 300 es
precision highp float;
in vec2 uv;
uniform sampler2D scene;
uniform sampler2D atlas;
uniform vec2 grid;
uniform vec2 viewport;

out vec4 frag;
void main(){
 vec2 pixel=gl_FragCoord.xy;
 vec2 cellSize=viewport/grid;
 vec2 cell=floor(pixel/cellSize);
 vec2 center=(cell+.5)/grid;
 // Average several samples inside the cell to reduce thin-triangle flicker.
 vec2 o=.22/grid;
 vec3 rgb=(texture(scene,center+o).rgb+texture(scene,center-o).rgb+
           texture(scene,center+vec2(o.x,-o.y)).rgb+texture(scene,center+vec2(-o.x,o.y)).rgb)*.25;
 // Preserve the full RGB color of each cell.
 vec3 displayColor=pow(clamp(rgb,0.,1.),vec3(.55));
 float lum=dot(displayColor,vec3(.2126,.7152,.0722));
 vec2 texel=1.0/vec2(textureSize(scene,0));
 float gx=dot(texture(scene,center+vec2(texel.x,0)).rgb-texture(scene,center-vec2(texel.x,0)).rgb,vec3(.2126,.7152,.0722));
 float gy=dot(texture(scene,center+vec2(0,texel.y)).rgb-texture(scene,center-vec2(0,texel.y)).rgb,vec3(.2126,.7152,.0722));
 float contrast=clamp(length(vec2(gx,gy))*1.8,0.,.25);
 float level=clamp(lum+contrast,0.,1.);
 int glyph=int(floor(level*15.999));
 vec2 local=fract(pixel/cellSize);
 local.y=1.-local.y;
 float mask=texture(atlas,vec2((float(glyph)+local.x)/16.,local.y)).a;
 frag=vec4(displayColor*mask,1.);
}
