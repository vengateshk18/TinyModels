/*
 * libtmunwd.so: a stand-alone copy of the NDK's LLVM libunwind, linked in
 * ahead of libpdfium.so for libgguf_lib.so.
 *
 * libgguf_lib.so imports _Unwind_Resume (called from every C++ cleanup landing
 * pad), _Unwind_GetIP and _Unwind_Backtrace. Its first DT_NEEDED entry used to
 * be libpdfium.so, which leaks an older libunwind through its dynamic symbol
 * table, so the Android linker bound those imports to pdfium's copy. A thrown
 * C++ exception then started in libc++_shared.so's private unwinder and resumed
 * in pdfium's, whose cursor libc++_shared's personality routine cannot read:
 * SIGBUS in __gxx_personality_v0 instead of a catchable error.
 *
 * All the code comes from libunwind.a via --whole-archive; this file only gives
 * the linker a translation unit. See patch-gguf-unwinder.sh.
 */
