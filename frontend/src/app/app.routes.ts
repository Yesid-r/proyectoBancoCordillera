import { Routes } from '@angular/router';
import { OtraOpcionPage } from './otra-opcion/otra-opcion.page';
import { TransferenciasPage } from './transferencias/paginas/transferencias/transferencias.page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'transferencias' },
  { path: 'transferencias', component: TransferenciasPage, title: 'Transferencias | Banco Cordillera' },
  { path: 'otra-opcion', component: OtraOpcionPage, title: 'Otra opción | Banco Cordillera' },
  { path: '**', redirectTo: 'transferencias' },
];
