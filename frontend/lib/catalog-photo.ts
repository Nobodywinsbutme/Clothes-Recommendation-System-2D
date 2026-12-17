export function catalogPhotoPath(image: string) {
  // The API mounts the items directory directly. Keep legacy DeepFashion subfolders.
  const relative = image.replace(/^\/?(?:img\/)?(?:all_outfits\/items\/)?/, "");
  return relative.split("/").map(encodeURIComponent).join("/");
}
