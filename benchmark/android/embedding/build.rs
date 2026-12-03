fn main() {
    let ort = std::env::var("POSA_ORT_DIR").expect("set POSA_ORT_DIR to the extracted Android AAR");
    cc::Build::new().cpp(true).std("c++17").cpp_link_stdlib(None)
        .include(format!("{ort}/headers")).file("encode.cpp").compile("posa_encode");
    println!("cargo:rustc-link-search=native={ort}/jni/arm64-v8a");
    println!("cargo:rustc-link-lib=dylib=onnxruntime");
    println!("cargo:rustc-link-lib=static=c++_static");
    println!("cargo:rustc-link-lib=static=c++abi");
    println!("cargo:rerun-if-changed=encode.cpp");
    println!("cargo:rerun-if-env-changed=POSA_ORT_DIR");
}
