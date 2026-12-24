package com.handcamera.ar;

import android.opengl.GLES11Ext;
import android.opengl.GLES30;

import com.handcamera.ar.core.Gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** The renderer's drawing calls on the phone's OpenGL ES. */
final class GlesGpu implements Gpu {
    private static final float[] SQUARE = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};

    GlesGpu() {
        FloatBuffer data = ByteBuffer.allocateDirect(SQUARE.length * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
        data.put(SQUARE).position(0);
        int[] id = new int[1];
        GLES30.glGenBuffers(1, id, 0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id[0]);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, SQUARE.length * 4, data, GLES30.GL_STATIC_DRAW);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0);
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        GLES30.glDisable(GLES30.GL_DITHER);
    }

    @Override
    public int program(String vertex, String fragment) {
        int program = GLES30.glCreateProgram();
        int v = shader(GLES30.GL_VERTEX_SHADER, vertex);
        int f = shader(GLES30.GL_FRAGMENT_SHADER, fragment);
        GLES30.glAttachShader(program, v);
        GLES30.glAttachShader(program, f);
        GLES30.glBindAttribLocation(program, 0, "aPos");
        GLES30.glLinkProgram(program);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES30.glGetProgramInfoLog(program));
        GLES30.glDeleteShader(v);
        GLES30.glDeleteShader(f);
        return program;
    }

    private static int shader(int type, String source) {
        int shader = GLES30.glCreateShader(type);
        GLES30.glShaderSource(shader, source);
        GLES30.glCompileShader(shader);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES30.glGetShaderInfoLog(shader));
        return shader;
    }

    @Override
    public int uniform(int program, String name) {
        return GLES30.glGetUniformLocation(program, name);
    }

    @Override
    public void use(int program) {
        GLES30.glUseProgram(program);
    }

    @Override
    public void set(int location, float a) {
        GLES30.glUniform1f(location, a);
    }

    @Override
    public void set(int location, float a, float b) {
        GLES30.glUniform2f(location, a, b);
    }

    @Override
    public void set(int location, float a, float b, float c) {
        GLES30.glUniform3f(location, a, b, c);
    }

    @Override
    public void set(int location, float a, float b, float c, float d) {
        GLES30.glUniform4f(location, a, b, c, d);
    }

    @Override
    public void set2(int location, float[] values, int count) {
        GLES30.glUniform2fv(location, count, values, 0);
    }

    @Override
    public void set4(int location, float[] values, int count) {
        GLES30.glUniform4fv(location, count, values, 0);
    }

    @Override
    public void setMatrix2(int location, float[] m) {
        GLES30.glUniformMatrix2fv(location, 1, false, m, 0);
    }

    @Override
    public void setMatrix3(int location, float[] m) {
        GLES30.glUniformMatrix3fv(location, 1, false, m, 0);
    }

    @Override
    public void setMatrix4(int location, float[] m) {
        GLES30.glUniformMatrix4fv(location, 1, false, m, 0);
    }

    @Override
    public void texture(int location, int unit, int texture, boolean external) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit);
        GLES30.glBindTexture(external ? GLES11Ext.GL_TEXTURE_EXTERNAL_OES : GLES30.GL_TEXTURE_2D, texture);
        GLES30.glUniform1i(location, unit);
    }

    @Override
    public void quad() {
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
    }

    @Override
    public int[] target(int width, int height) {
        int texture = newTexture(GLES30.GL_TEXTURE_2D);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null);
        int[] framebuffer = new int[1];
        GLES30.glGenFramebuffers(1, framebuffer, 0);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0]);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, texture, 0);
        int status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("framebuffer " + status);
        return new int[] {framebuffer[0], texture};
    }

    @Override
    public void deleteTarget(int[] target) {
        GLES30.glDeleteFramebuffers(1, target, 0);
        GLES30.glDeleteTextures(1, target, 1);
    }

    @Override
    public void into(int framebuffer, int width, int height) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer);
        GLES30.glViewport(0, 0, width, height);
    }

    @Override
    public void viewport(int x, int y, int width, int height) {
        GLES30.glViewport(x, y, width, height);
    }

    @Override
    public void clear(float r, float g, float b, float a) {
        GLES30.glClearColor(r, g, b, a);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
    }

    @Override
    public void blend(boolean on) {
        if (on) {
            GLES30.glEnable(GLES30.GL_BLEND);
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        } else {
            GLES30.glDisable(GLES30.GL_BLEND);
        }
    }

    /** New texture, smooth and clamped, left bound. */
    static int newTexture(int kind) {
        int[] id = new int[1];
        GLES30.glGenTextures(1, id, 0);
        GLES30.glBindTexture(kind, id[0]);
        GLES30.glTexParameteri(kind, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(kind, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(kind, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(kind, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        return id[0];
    }
}
