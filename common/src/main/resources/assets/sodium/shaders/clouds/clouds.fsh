#version 150

#import <sodium:include/fog.glsl>

uniform mat4 ProjMat;
uniform vec4 ColorModulator;

in vec4 vertexColor;
in float vertexDistance;

out vec4 fragColor;

// Custom cloud fog algorithm by Balint, for use in Sodium
void main() {
    vec4 color = vertexColor * ColorModulator;

    if (color.a < 0.1) {
        discard;
    }

    fragColor = _linearFog(color, vertexDistance, u_FogColor, u_FogStart, u_FogEnd);
}

