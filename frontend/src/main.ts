import { createApp, defineAsyncComponent } from 'vue'
import App from './App.vue'
import './styles.css'
import './redesign.css'
import './model-layout.css'
import './operator.css'
import './workspace-console.css'
import './workbench-layout.css'
import './llm-chat.css'

const operatorPath = window.location.pathname === '/admin' || window.location.pathname.startsWith('/admin/')
const root = operatorPath ? defineAsyncComponent(() => import('./OperatorApp.vue')) : App
createApp(root).mount('#app')
