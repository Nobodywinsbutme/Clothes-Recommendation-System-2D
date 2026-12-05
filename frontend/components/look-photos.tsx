import { imageUrl } from "@/lib/studio-context";
import type { Outfit } from "@/lib/outfits";

export default function LookPhotos({ outfit }: { outfit: Outfit }) {
  return <div style={{display:"flex",width:"100%",height:"100%",position:"absolute",inset:0}}>
    {(outfit.items?.map(i => ({ src:imageUrl(i), alt:i.color+" "+i.category })) ??
      [{src:outfit.image, alt:outfit.description}]).map(photo =>
      <img key={photo.src} src={photo.src} alt={photo.alt}
        style={{width:0,flex:1,height:"100%",objectFit:"contain"}} />)}
  </div>;
}
