/** Configuracoes fixas da aplicacao. */
export const APP_CONFIG = {
  name: 'ParkingPro',
  tagline: 'Gestão Inteligente de Estacionamentos',
  company: 'ParkingPro',
  /** Prefixo de todas as chamadas a API. Em dev e proxied (proxy.conf.json); em producao, pelo nginx. */
  apiBase: '/api/v1',
} as const;
