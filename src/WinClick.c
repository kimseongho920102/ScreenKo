#include <windows.h>
#include <jni.h>

// Only change windows owned by this JVM. Swing uses uniform opacity for these windows.
JNIEXPORT jboolean JNICALL Java_WinClick_set(JNIEnv *env, jclass cls, jstring title, jboolean pass) {
    (void)cls;
    const jchar *chars = (*env)->GetStringChars(env, title, NULL);
    if (!chars) return JNI_FALSE;
    WCHAR name[160] = {0};
    jsize len = (*env)->GetStringLength(env, title);
    if (len < 160) CopyMemory(name, chars, len * sizeof(WCHAR));
    (*env)->ReleaseStringChars(env, title, chars);
    if (!name[0]) return JNI_FALSE;
    HWND w = NULL;
    DWORD pid = 0;
    while ((w = FindWindowExW(NULL, w, NULL, name)) != NULL) {
        GetWindowThreadProcessId(w, &pid);
        if (pid == GetCurrentProcessId()) {
            LONG_PTR style = GetWindowLongPtrW(w, GWL_EXSTYLE);
            if (pass && !(style & WS_EX_LAYERED)) return JNI_FALSE;
            LONG_PTR next = pass ? style | WS_EX_TRANSPARENT : style & ~WS_EX_TRANSPARENT;
            SetLastError(0);
            if (!SetWindowLongPtrW(w, GWL_EXSTYLE, next) && GetLastError()) return JNI_FALSE;
            return !!(GetWindowLongPtrW(w, GWL_EXSTYLE) & WS_EX_TRANSPARENT) == !!pass;
        }
    }
    return JNI_FALSE;
}
