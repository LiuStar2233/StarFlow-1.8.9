package io.starflow.platform;

import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL11.glMultMatrixf;
import static org.lwjgl.system.MemoryStack.stackPush;

/** OpenGL projection helpers formerly supplied by the removed GLU binding. */
public final class GLProjection {
    private GLProjection() {
    }

    public static void perspective(float fieldOfView, float aspect, float near, float far) {
        float cotangent = (float) (1.0D / Math.tan(Math.toRadians(fieldOfView) * 0.5D));
        try (MemoryStack stack = stackPush()) {
            FloatBuffer matrix = stack.mallocFloat(16);
            for (int i = 0; i < 16; i++) {
                matrix.put(i, 0.0F);
            }
            matrix.put(0, cotangent / aspect);
            matrix.put(5, cotangent);
            matrix.put(10, (far + near) / (near - far));
            matrix.put(11, -1.0F);
            matrix.put(14, 2.0F * far * near / (near - far));
            matrix.put(15, 0.0F);
            glMultMatrixf(matrix);
        }
    }

    public static boolean unproject(float windowX, float windowY, float windowZ,
                                    FloatBuffer modelView, FloatBuffer projection,
                                    IntBuffer viewport, FloatBuffer result) {
        if (viewport.get(2) == 0 || viewport.get(3) == 0) {
            return false;
        }

        Matrix4f inverse = new Matrix4f().set(projection).mul(new Matrix4f().set(modelView));
        if (inverse.determinant() == 0.0F) {
            return false;
        }
        inverse.invert();

        float x = (windowX - viewport.get(0)) / viewport.get(2) * 2.0F - 1.0F;
        float y = (windowY - viewport.get(1)) / viewport.get(3) * 2.0F - 1.0F;
        float z = windowZ * 2.0F - 1.0F;
        Vector4f object = inverse.transform(new Vector4f(x, y, z, 1.0F));
        if (object.w == 0.0F) {
            return false;
        }

        float reciprocalW = 1.0F / object.w;
        result.put(0, object.x * reciprocalW);
        result.put(1, object.y * reciprocalW);
        result.put(2, object.z * reciprocalW);
        return true;
    }

    public static String errorString(int error) {
        switch (error) {
            case 0:
                return "No error";
            case 1280:
                return "Invalid enum";
            case 1281:
                return "Invalid value";
            case 1282:
                return "Invalid operation";
            case 1283:
                return "Stack overflow";
            case 1284:
                return "Stack underflow";
            case 1285:
                return "Out of memory";
            case 1286:
                return "Invalid framebuffer operation";
            default:
                return "Unknown OpenGL error (" + error + ")";
        }
    }
}
