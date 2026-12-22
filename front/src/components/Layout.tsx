import { useEffect } from 'react';
import { Outlet } from 'react-router-dom';
import Header from './Header';
import Footer from './Footer';
import ScrollAlNavegar from './ScrollAlNavegar';
import { useProductStore } from '../store/productStore';
import { validarSesionGuardada } from '../services/api';

export default function Layout() {
  const fetchCategorias = useProductStore((s) => s.fetchCategorias);

  // Header y Footer listan las categorías en su navegación.
  useEffect(() => {
    fetchCategorias();
  }, [fetchCategorias]);

  // Con un token guardado, confirma una vez que la API lo siga aceptando (ver services/api.ts).
  useEffect(() => {
    validarSesionGuardada();
  }, []);

  return (
    <div className="min-h-screen flex flex-col">
      <ScrollAlNavegar />
      <Header />
      <main className="flex-grow animate-[fadeIn_0.4s_ease-out]">
        <Outlet />
      </main>
      <Footer />
    </div>
  );
}
