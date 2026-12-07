import {
  BarChart3,
  FileText,
  Gauge,
  SlidersHorizontal,
  Sparkles,
  Workflow,
  type LucideIcon,
} from "lucide-react";

export interface NavigationItem {
  path: string;
  label: string;
  description: string;
  icon: LucideIcon;
}

export const navigationItems: NavigationItem[] = [
  {
    path: "/",
    label: "Dashboard",
    description: "Your planning workspace at a glance.",
    icon: Gauge,
  },
  {
    path: "/documents",
    label: "Documents",
    description: "Keep source documents for your plan in one place.",
    icon: FileText,
  },
  {
    path: "/assumptions",
    label: "Assumptions",
    description: "Set and review the inputs behind your plan.",
    icon: SlidersHorizontal,
  },
  {
    path: "/financial-model",
    label: "Financial model",
    description: "Explore historical financial statements.",
    icon: BarChart3,
  },
  {
    path: "/forecast-scenarios",
    label: "Forecast & scenarios",
    description: "Compare planning scenarios and forecasts.",
    icon: Workflow,
  },
  {
    path: "/reports",
    label: "Reports",
    description: "Prepare a clear view of your financial plan.",
    icon: Sparkles,
  },
];
