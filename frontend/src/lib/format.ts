const PAISE_PER_RUPEE = 100;

export function formatMoney(paise: number): string {
  return new Intl.NumberFormat('en-IN', {
    style: 'currency', currency: 'INR', minimumFractionDigits: paise % PAISE_PER_RUPEE === 0 ? 0 : 2,
  }).format(paise / PAISE_PER_RUPEE);
}
