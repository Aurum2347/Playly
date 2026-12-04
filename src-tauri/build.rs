fn main() {
  /* Сборка для Microsoft Store (npm run msix): без самоустановки и самообновления, см. src/install.rs */
  println!("cargo:rerun-if-env-changed=PLAYLY_STORE");
  println!("cargo:rerun-if-changed=playly.manifest");
  let windows = tauri_build::WindowsAttributes::new().app_manifest(include_str!("playly.manifest"));
  tauri_build::try_build(tauri_build::Attributes::new().windows_attributes(windows)).expect("tauri build");
}
