import { notification } from "ant-design-vue";
import { newlyEarned } from "./rules";

export function announce(...args: Parameters<typeof newlyEarned>) {
  const badges = newlyEarned(...args);
  if (!badges.length) return;
  notification.success({
    message: "🏆 解锁成就 · " + badges.map(b => b.title).join("、"),
    description: badges.map(b => b.rule).join(" · "),
    placement: "topRight",
    duration: 4,
    style: { maxWidth: "calc(100vw - 48px)" },
  });
}
