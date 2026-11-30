#version 150

// PoxMap: the map picture turned into ink on old paper (outlines, water hatching, a light wash for dark ground)

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform vec2 TexelSize;
uniform float Pixel;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

const vec3 INK = vec3(0.19, 0.12, 0.07);

vec2 cell(vec2 uv) {
    if (Pixel <= 0.0) return uv;
    vec2 p = TexelSize * Pixel;
    return (floor(uv / p) + 0.5) * p;
}

vec4 at(vec2 uv, vec2 o) {
    float step = Pixel > 0.0 ? Pixel : 1.0;
    return texture(Sampler0, uv + o * TexelSize * step);
}

float lum(vec4 c) {
    return dot(c.rgb, vec3(0.3, 0.59, 0.11));
}

float water(vec4 c) {
    return (c.a > 0.5 && c.b > c.g + 0.05 && c.b > c.r + 0.12) ? 1.0 : 0.0;
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec2 uv = cell(texCoord0);
    vec4 c = at(uv, vec2(0.0));
    // neighbours for outlines (Sobel on brightness, alpha and water)
    float l[9];
    float a[9];
    float wt[9];
    int k = 0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec4 n = at(uv, vec2(float(i), float(j)));
            l[k] = lum(n) * n.a;
            a[k] = n.a;
            wt[k] = water(n);
            k++;
        }
    }
    float gxl = -l[0] - 2.0 * l[3] - l[6] + l[2] + 2.0 * l[5] + l[8];
    float gyl = -l[0] - 2.0 * l[1] - l[2] + l[6] + 2.0 * l[7] + l[8];
    float gxa = -a[0] - 2.0 * a[3] - a[6] + a[2] + 2.0 * a[5] + a[8];
    float gya = -a[0] - 2.0 * a[1] - a[2] + a[6] + 2.0 * a[7] + a[8];
    float gxw = -wt[0] - 2.0 * wt[3] - wt[6] + wt[2] + 2.0 * wt[5] + wt[8];
    float gyw = -wt[0] - 2.0 * wt[1] - wt[2] + wt[6] + 2.0 * wt[7] + wt[8];
    float edge = smoothstep(0.10, 0.45, length(vec2(gxl, gyl)));
    edge = max(edge, smoothstep(0.5, 1.5, length(vec2(gxa, gya))));
    edge = max(edge, smoothstep(0.5, 1.5, length(vec2(gxw, gyw))));

    float ink = edge * 0.85;
    vec2 fc = gl_FragCoord.xy;
    if (Pixel > 0.0) fc = floor(fc / Pixel);
    if (c.a > 0.02) {
        float w = water(c);
        float L = lum(c);
        if (w > 0.5) {
            // water: a light wash and wavy hatching
            float wave = sin((fc.y + sin(fc.x * 0.09) * 2.2) * 0.62);
            ink = max(ink, 0.10 + smoothstep(0.82, 1.0, wave) * 0.40);
        } else {
            // land: darker ground gets a wash and a stipple, light ground stays paper
            float tone = smoothstep(0.62, 0.22, L);
            float stip = hash(floor(fc)) < tone * 0.55 ? 0.30 : 0.0;
            ink = max(ink, tone * 0.32 + stip);
        }
        ink *= c.a;
    }
    fragColor = vec4(INK, clamp(ink, 0.0, 1.0)) * ColorModulator * vertexColor;
}
