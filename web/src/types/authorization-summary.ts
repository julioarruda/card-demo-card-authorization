// Tipos da operação interact-account-authorization-summary (API-1 da 007).
// Espelham os DTOs do api: nomes em snake_case e campo sem valor omitido (opcional).

export type AuthorizationSummaryAction =
  | 'ENTER'
  | 'PF3'
  | 'BACK_TO_MENU'
  | 'PF1'
  | 'PF2'
  | 'PF4'
  | 'PF5'
  | 'PF6'
  | 'PF7'
  | 'PF8'
  | 'PF9'
  | 'PF10'
  | 'PF11'
  | 'PF12';

export interface AuthorizationSummaryInteraction {
  action: AuthorizationSummaryAction;
  // Texto como digitado, sem tratamento.
  account_id: string;
}

export interface AuthorizationSummaryNavigation {
  target: 'main_menu';
  url: string;
}

export interface AuthorizationSummaryCustomer {
  customer_id?: number;
  name?: string;
  address_line_1?: string;
  address_line_2?: string;
  phone?: string;
}

export interface AuthorizationSummaryAccount {
  account_id?: number;
  credit_limit?: number;
  cash_credit_limit?: number;
}

export interface AuthorizationSummaryTotals {
  approved_auth_count?: number;
  approved_auth_amount?: number;
  declined_auth_count?: number;
  declined_auth_amount?: number;
  credit_balance?: number;
  cash_balance?: number;
}

export type AuthorizationSummaryErrorCode =
  | 'account_id_required'
  | 'account_id_not_numeric'
  | 'account_id_invalid_length'
  | 'invalid_key'
  | 'account_not_found_in_xref'
  | 'account_not_found'
  | 'customer_not_found'
  | 'xref_unavailable'
  | 'account_unavailable'
  | 'customer_unavailable'
  | 'summary_unavailable';

// Corpo de 200, 404, 422 e 503.
export interface AuthorizationSummaryScreen {
  account_id?: string;
  message?: string;
  error_code?: AuthorizationSummaryErrorCode;
  focus_field?: 'account_id';
  navigation?: AuthorizationSummaryNavigation;
  customer?: AuthorizationSummaryCustomer;
  account?: AuthorizationSummaryAccount;
  summary?: AuthorizationSummaryTotals;
}

// Corpo de 401 e 403.
export interface AuthorizationSummaryAccessError {
  status: 'F';
  code: 'unauthenticated' | 'forbidden';
  message?: string;
}

export type AuthorizationSummaryResponseBody =
  | AuthorizationSummaryScreen
  | AuthorizationSummaryAccessError;

// O que o serviço devolve: o corpo recebido e o status, sem lançar erro nos status da API-1.
export interface AuthorizationSummaryResult {
  data: AuthorizationSummaryResponseBody;
  status: number;
}
