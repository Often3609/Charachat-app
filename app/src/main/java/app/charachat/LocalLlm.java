package app.charachat;

/** Thin wrapper over the native llama.cpp engine (libcharallm.so). */
final class LocalLlm {
    static boolean ok;
    static String loadError = "";
    static {
        try { System.loadLibrary("charallm"); ok = true; }
        catch (Throwable t) { ok = false; loadError = String.valueOf(t.getMessage()); }
    }
    private LocalLlm() {}
    static native void nInit(String nativeLibDir);
    static native String nLoad(String path, int nctx);   // null on success, else an error message
    static native void nUnload();
    static native String nInfo();
    static native String nStart(String[] roles, String[] texts, float temp, int maxTokens, int topK, float topP, float repPen, float freqPen, boolean skipThink);
    static native int nPrefill();                          // 0..100 percent, -1 error, -2 stopped
    static native int nPromptTokens();
    static native int nReused();
    static native int nThreads();
    static native String nSysInfo();   // null on success
    static native byte[] nNext();                          // UTF-8 bytes; null when finished
    static native void nStop();
}
