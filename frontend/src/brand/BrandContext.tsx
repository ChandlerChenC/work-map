import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { api } from '../api/client';

interface BrandContextValue {
  systemTitle: string;
  refreshBrand: () => Promise<void>;
}

const BrandContext = createContext<BrandContextValue>({
  systemTitle: 'WorkMap',
  refreshBrand: async () => undefined,
});

export function BrandProvider({ children }: { children: ReactNode }) {
  const [systemTitle, setSystemTitle] = useState('WorkMap');

  const apply = useCallback((title: string) => {
    const value = title && title.trim() ? title.trim() : 'WorkMap';
    setSystemTitle(value);
    document.title = value;
  }, []);

  const refreshBrand = useCallback(async () => {
    try {
      const res = await api.get<{ systemTitle: string }>('/api/public/config');
      apply(res.systemTitle);
    } catch {
      apply('WorkMap');
    }
  }, [apply]);

  useEffect(() => {
    refreshBrand();
  }, [refreshBrand]);

  const value = useMemo(() => ({ systemTitle, refreshBrand }), [systemTitle, refreshBrand]);
  return <BrandContext.Provider value={value}>{children}</BrandContext.Provider>;
}

export function useBrand() {
  return useContext(BrandContext);
}