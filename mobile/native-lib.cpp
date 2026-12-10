#include <jni.h>
#include <string>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <unistd.h>
#include "node.h"

// JNI bridge to the embedded Node runtime (libnode.so, nodejs-mobile).
// The Java/Kotlin side is com.vortex.app.NodeBridge — the exported symbol
// names must match that class exactly.

extern "C" JNIEXPORT void JNICALL
Java_com_vortex_app_NodeBridge_nativeSetEnv(
        JNIEnv *env, jobject /* this */, jstring name, jstring value) {
    const char *cName = env->GetStringUTFChars(name, 0);
    const char *cValue = env->GetStringUTFChars(value, 0);
    setenv(cName, cValue, 1);
    env->ReleaseStringUTFChars(name, cName);
    env->ReleaseStringUTFChars(value, cValue);
}

// Node's libUV requires all arguments to be on contiguous memory.
extern "C" JNIEXPORT jint JNICALL
Java_com_vortex_app_NodeBridge_startNodeWithArguments(
        JNIEnv *env, jobject /* this */, jobjectArray arguments) {
    jsize argument_count = env->GetArrayLength(arguments);

    int c_arguments_size = 0;
    for (int i = 0; i < argument_count; i++) {
        c_arguments_size += strlen(env->GetStringUTFChars(
                (jstring) env->GetObjectArrayElement(arguments, i), 0));
        c_arguments_size++;
    }

    char *args_buffer = (char *) calloc(c_arguments_size, sizeof(char));
    char *argv[argument_count];
    char *current_args_position = args_buffer;

    for (int i = 0; i < argument_count; i++) {
        const char *current_argument = env->GetStringUTFChars(
                (jstring) env->GetObjectArrayElement(arguments, i), 0);
        strncpy(current_args_position, current_argument, strlen(current_argument));
        argv[i] = current_args_position;
        current_args_position += strlen(current_args_position) + 1;
    }

    // Send Node's stdout/stderr to the app log file when asked — in an app
    // process both normally go nowhere, which would hide server failures.
    if (const char *log_path = getenv("VORTEX_NODE_LOG")) {
        int fd = open(log_path, O_WRONLY | O_CREAT | O_TRUNC | O_APPEND | O_CLOEXEC, 0600);
        if (fd >= 0) {
            dup2(fd, STDOUT_FILENO);
            dup2(fd, STDERR_FILENO);
            close(fd);
        }
    }

    int node_result = node::Start(argument_count, argv);
    free(args_buffer);
    return static_cast<jint>(node_result);
}
