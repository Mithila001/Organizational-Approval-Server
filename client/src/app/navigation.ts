import { Activity, Building2, ClipboardCheck, FileText, GitFork, History, LayoutDashboard, Settings, ShieldCheck, Users, Workflow, ListChecks, UserRoundCog, RotateCcw } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import type { Profile } from '../api/types'
export interface NavigationItem {label:string;to:string;icon:LucideIcon;end?:boolean;capabilities?:string[];superOnly?:boolean}
type Group={label:string;items:NavigationItem[]}
export const navigationGroups:Group[]=[
  {label:'Workspace',items:[{label:'Dashboard',to:'/',icon:LayoutDashboard,end:true},{label:'Work Queue',to:'/work-queue',icon:ClipboardCheck},{label:'Letters',to:'/letters',icon:FileText},{label:'My Workflows',to:'/my-workflows',icon:GitFork}]},
  {label:'Administration',items:[{label:'Employees',to:'/users',icon:Users,capabilities:['user.read','user.create']},{label:'Units',to:'/units',icon:Building2,capabilities:['unit.read','unit.manage']},{label:'Roles & Permissions',to:'/roles',icon:ShieldCheck,superOnly:true},{label:'Workflows',to:'/workflows',icon:Workflow,capabilities:['workflow.read_config']},{label:'Audit history',to:'/audit',icon:History,capabilities:['audit.read']}]},
  {label:'Preferences',items:[{label:'Settings',to:'/settings',icon:Settings}]}
]
const systemItems:NavigationItem[]=[{label:'System overview',to:'/system/overview',icon:Activity},{label:'Organization setup',to:'/system/setup',icon:Building2},{label:'Profile fields',to:'/system/profile-fields',icon:UserRoundCog},{label:'Reason policies',to:'/system/policies',icon:ListChecks},{label:'Factory reset',to:'/system/factory-reset',icon:RotateCcw}]
export function visibleNavigation(profile?:Profile):Group[]{
  if(!profile)return []
  const system=profile.principalKind==='SUPER_USER'||profile.roleKey==='SUPER_USER'
  if(system){
    if(profile.setupState==='RESETTING'||profile.setupState==='RESET_FAILED')return [{label:'Recovery',items:systemItems.filter(i=>i.to==='/system/factory-reset')}]
    const admin=navigationGroups[1].items.filter(i=>profile.setupState==='ACTIVE'||i.to==='/units'||i.to==='/roles')
    return [{label:'System',items:systemItems},{label:'Administration',items:admin}]
  }
  return navigationGroups.map(g=>({...g,items:g.items.filter(i=>!i.superOnly&&(!i.capabilities||i.capabilities.some(k=>profile.capabilities.includes(k))))})).filter(g=>g.items.length)
}
