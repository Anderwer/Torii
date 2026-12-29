package com.winlator.renderer.material;

public class WindowMaterial extends ShaderMaterial {
    public final Uniforms uniforms = new Uniforms();

    public static class Uniforms {
        public final Uniform xform = new Uniform("xform");
        public final Uniform viewSize = new Uniform("viewSize");
        public final Uniform texture = new Uniform("texture");
        public final Uniform noAlpha = new Uniform("noAlpha");
        public final Uniform flipY = new Uniform("flipY");
        public final Uniform uvRect = new Uniform("uvRect");
    }

    @Override
    protected String getVertexShader() {
        return String.join("\n",
            "uniform float xform[6];",
            "uniform vec2 viewSize;",
            "uniform bool flipY;",
            "uniform vec4 uvRect;",

            "in vec2 position;",
            "out vec2 vUV;",

            "void main() {",
                "vec2 baseUV = vec2(position.x, flipY ? (1.0 - position.y) : position.y);",
                "vUV = uvRect.xy + baseUV * (uvRect.zw - uvRect.xy);",
                "vec2 transformedPos = applyXForm(position, xform);",
                "gl_Position = vec4(2.0 * transformedPos.x / viewSize.x - 1.0, 1.0 - 2.0 * transformedPos.y / viewSize.y, 0.0, 1.0);",
            "}"
        );
    }

    @Override
    protected String getFragmentShader() {
        return String.join("\n",
            "precision highp float;",

            "uniform sampler2D windowTexture;",
            "uniform float noAlpha;",
            "in vec2 vUV;",

            "layout(location = 0) out vec4 outFragColor;",

            // 放大采样用 Catmull-Rom 三次卷积（思路同 Magpie 的 Bicubic 放大）：
            // GL 默认双线性只做线性插值，放大后文字边缘会很糊；三次卷积的
            // 负瓣能保住边缘对比度。1:1 或缩小显示时仍走原始纹理采样，不改变原貌。
            "float cubicWeight(float x) {",
                "x = abs(x);",
                "if (x <= 1.0) return (1.5 * x - 2.5) * x * x + 1.0;",
                "if (x < 2.0) return ((-0.5 * x + 2.5) * x - 4.0) * x + 2.0;",
                "return 0.0;",
            "}",

            "vec4 sampleCatmullRom(vec2 uv, vec2 texSize) {",
                "vec2 p = uv * texSize - 0.5;",
                "vec2 base = floor(p);",
                "vec2 f = p - base;",
                "float wx0 = cubicWeight(-1.0 - f.x);",
                "float wx1 = cubicWeight(-f.x);",
                "float wx2 = cubicWeight(1.0 - f.x);",
                "float wx3 = cubicWeight(2.0 - f.x);",
                "float wy0 = cubicWeight(-1.0 - f.y);",
                "float wy1 = cubicWeight(-f.y);",
                "float wy2 = cubicWeight(1.0 - f.y);",
                "float wy3 = cubicWeight(2.0 - f.y);",
                "vec2 inv = 1.0 / texSize;",
                "vec4 c0 = texture(windowTexture, (base + vec2(-1.0, -1.0) + 0.5) * inv) * wx0",
                    " + texture(windowTexture, (base + vec2(0.0, -1.0) + 0.5) * inv) * wx1",
                    " + texture(windowTexture, (base + vec2(1.0, -1.0) + 0.5) * inv) * wx2",
                    " + texture(windowTexture, (base + vec2(2.0, -1.0) + 0.5) * inv) * wx3;",
                "vec4 c1 = texture(windowTexture, (base + vec2(-1.0, 0.0) + 0.5) * inv) * wx0",
                    " + texture(windowTexture, (base + vec2(0.0, 0.0) + 0.5) * inv) * wx1",
                    " + texture(windowTexture, (base + vec2(1.0, 0.0) + 0.5) * inv) * wx2",
                    " + texture(windowTexture, (base + vec2(2.0, 0.0) + 0.5) * inv) * wx3;",
                "vec4 c2 = texture(windowTexture, (base + vec2(-1.0, 1.0) + 0.5) * inv) * wx0",
                    " + texture(windowTexture, (base + vec2(0.0, 1.0) + 0.5) * inv) * wx1",
                    " + texture(windowTexture, (base + vec2(1.0, 1.0) + 0.5) * inv) * wx2",
                    " + texture(windowTexture, (base + vec2(2.0, 1.0) + 0.5) * inv) * wx3;",
                "vec4 c3 = texture(windowTexture, (base + vec2(-1.0, 2.0) + 0.5) * inv) * wx0",
                    " + texture(windowTexture, (base + vec2(0.0, 2.0) + 0.5) * inv) * wx1",
                    " + texture(windowTexture, (base + vec2(1.0, 2.0) + 0.5) * inv) * wx2",
                    " + texture(windowTexture, (base + vec2(2.0, 2.0) + 0.5) * inv) * wx3;",
                "return clamp(c0 * wy0 + c1 * wy1 + c2 * wy2 + c3 * wy3, 0.0, 1.0);",
            "}",

            "void main() {",
                "vec2 texSize = vec2(textureSize(windowTexture, 0));",
                "vec2 texelsPerPixel = fwidth(vUV) * texSize;",
                "vec4 texelColor = min(texelsPerPixel.x, texelsPerPixel.y) < 0.95",
                    " ? sampleCatmullRom(vUV, texSize) : texture(windowTexture, vUV);",
                "outFragColor = vec4(texelColor.rgb, max(texelColor.a, noAlpha));",
            "}"
        );
    }
}
