import { createApp } from "vue";
import { createPinia } from "pinia";
import { createRouter, createWebHashHistory } from "vue-router";
import Ant from "ant-design-vue";
import "ant-design-vue/dist/reset.css";
import "./style.scss";
import Root from "./Root.vue";
const router = createRouter({
  history: createWebHashHistory(),
  routes: [{ path: "/:page?", component: Root }],
});
createApp(Root).use(createPinia()).use(router).use(Ant).mount("#app");
