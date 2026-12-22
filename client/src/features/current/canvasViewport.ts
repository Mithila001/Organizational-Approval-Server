import type { Position } from './graphModel'

export type CanvasCamera=Position&{zoom:number}
export const MIN_ZOOM=.15,MAX_ZOOM=1.8

export function screenToWorld(camera:CanvasCamera,point:Position):Position{
  return {x:(point.x-camera.x)/camera.zoom,y:(point.y-camera.y)/camera.zoom}
}
export function zoomCamera(camera:CanvasCamera,zoom:number,anchor:Position):CanvasCamera{
  const z=Math.max(MIN_ZOOM,Math.min(MAX_ZOOM,zoom))
  const world=screenToWorld(camera,anchor)
  return {x:anchor.x-world.x*z,y:anchor.y-world.y*z,zoom:z}
}
export function panCamera(camera:CanvasCamera,delta:Position):CanvasCamera{
  return {...camera,x:camera.x+delta.x,y:camera.y+delta.y}
}
export function centerCamera(camera:CanvasCamera,point:Position,size:Position):CanvasCamera{
  return {...camera,x:size.x/2-point.x*camera.zoom,y:size.y/2-point.y*camera.zoom}
}
export function fitCamera(bounds:{left:number;top:number;right:number;bottom:number},size:Position):CanvasCamera{
  const z=Math.max(MIN_ZOOM,Math.min(1, (size.x-48)/Math.max(1,bounds.right-bounds.left),(size.y-48)/Math.max(1,bounds.bottom-bounds.top)))
  return centerCamera({x:0,y:0,zoom:z},{x:(bounds.left+bounds.right)/2,y:(bounds.top+bounds.bottom)/2},size)
}
