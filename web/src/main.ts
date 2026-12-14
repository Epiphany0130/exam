import { createApp } from "vue";
import { createPinia } from "pinia";
import { createRouter, createWebHashHistory } from "vue-router";
import {
  Button,
  Checkbox,
  ConfigProvider,
  Drawer,
  Empty,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Progress,
  Radio,
  Segmented,
  Select,
  Spin,
  Switch,
  Typography,
} from "ant-design-vue";
import "ant-design-vue/dist/reset.css";
import "./style.scss";
import Root from "./Root.vue";
const router = createRouter({
  history: createWebHashHistory(),
  routes: [{ path: "/:page?", component: Root }],
});
const app = createApp(Root).use(createPinia()).use(router);
for (const component of [
  Button,
  Checkbox,
  ConfigProvider,
  Drawer,
  Empty,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Progress,
  Radio,
  Segmented,
  Select,
  Spin,
  Switch,
  Typography,
])
  app.use(component);
app.mount("#app");
