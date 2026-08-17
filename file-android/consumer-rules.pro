# Shizuku 用户服务由 Shizuku starter 通过反射(Class.forName)实例化,必须保留
-keep class io.github.qbhx224.lintfile.io.service.ShizukuFileService { *; }
-keep class io.github.qbhx224.lintfile.io.service.FileEntry { *; }
-keep class io.github.qbhx224.lintfile.io.service.IFileService { *; }
