#version 300 es
precision highp float;
in highp vec2 v_TexCoord;
uniform sampler2D u_Texture;
uniform vec4 u_Region;
uniform bool u_Circle;
out vec4 outColor;

void main() {
    // OES transform was applied on import. Convert top-left edges to GL's bottom-left FBO.
    vec2 uv = mix(vec2(u_Region.x, 1.0 - u_Region.w),
                  vec2(u_Region.z, 1.0 - u_Region.y), v_TexCoord);
    float coverage = 1.0;
    if (u_Circle) {
        float d = length(v_TexCoord - 0.5);
        float aa = max(fwidth(d), 0.00001);
        coverage = 1.0 - smoothstep(0.5 - aa, 0.5, d);
    }
    outColor = vec4(texture(u_Texture, uv).rgb, coverage);
}
