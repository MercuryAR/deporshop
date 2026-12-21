import type { ReactNode } from 'react';

interface ErrorCargaProps {
  mensaje: string;
  onReintentar: () => void;
  children?: ReactNode;
}

export default function ErrorCarga({ mensaje, onReintentar, children }: ErrorCargaProps) {
  return (
    <div className="text-center py-16">
      <p className="text-error font-semibold mb-6" role="alert">{mensaje}</p>
      <div className="flex flex-wrap justify-center gap-3">
        <button type="button" className="btn-primary" onClick={onReintentar}>
          Reintentar
        </button>
        {children}
      </div>
    </div>
  );
}
