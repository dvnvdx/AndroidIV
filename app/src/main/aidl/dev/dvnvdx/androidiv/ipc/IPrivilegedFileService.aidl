package dev.dvnvdx.androidiv.ipc;

import android.os.ParcelFileDescriptor;

/**
 * Runs inside a Shizuku user service, i.e. as the shell (or root) user. All paths are absolute.
 */
interface IPrivilegedFileService {
    boolean exists(String path) = 1;
    boolean isDirectory(String path) = 2;
    String[] list(String path) = 3;
    void mkdirs(String path) = 4;
    ParcelFileDescriptor openRead(String path) = 5;
    ParcelFileDescriptor openWrite(String path) = 6;
    void delete(String path) = 7;
    void rename(String from, String to) = 8;
    long length(String path) = 9;
    String canonicalPath(String path) = 10;
    String describe() = 11;

    // Reserved transaction code used by Shizuku to stop the user service.
    void destroy() = 16777114;
}
