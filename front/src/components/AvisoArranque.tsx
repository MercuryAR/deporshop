import { useEffect, useState } from 'react';

const DEMORA_AVISO_MS = 5_000;

// La API se duerme por inactividad y la primera respuesta puede tardar más de un minuto.
// El contenedor role="status" se monta vacío para que el lector de pantalla anuncie el texto al aparecer.
export default function AvisoArranque() {
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => setVisible(true), DEMORA_AVISO_MS);
    return () => clearTimeout(timer);
  }, []);

  return (
    <div role="status">
      {visible && (
        <p className="bg-menta text-bosque text-center text-body-sm px-4 py-2 border-b border-borde">
          Estamos iniciando el servidor, puede tardar hasta un minuto y medio.
        </p>
      )}
    </div>
  );
}
