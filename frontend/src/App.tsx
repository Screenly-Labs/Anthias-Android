import { createBrowserRouter, Outlet, RouterProvider } from 'react-router-dom'
import { Layout } from './components/Layout'
import { ManagedGate } from './components/ManagedGate'
import { SocketInit } from './components/SocketInit'
import Home from './pages/Home'
import Settings from './pages/Settings'
import SystemInfo from './pages/SystemInfo'

const router = createBrowserRouter([
  {
    path: '/',
    element: (
      <ManagedGate>
        <SocketInit />
        <Layout>
          <Outlet />
        </Layout>
      </ManagedGate>
    ),
    children: [
      { index: true, element: <Home /> },
      { path: 'settings', element: <Settings /> },
      { path: 'system-info', element: <SystemInfo /> },
    ],
  },
])

export default function App() {
  return <RouterProvider router={router} />
}
