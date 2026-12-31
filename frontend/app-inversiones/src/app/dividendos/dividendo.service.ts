import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { CrearDividendo, Dividendo, ListaDividendos } from './dividendo.model';

/** En el MVP los dividendos no se editan ni se eliminan: solo se registran y consultan. */
@Injectable({ providedIn: 'root' })
export class DividendoService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/v1/dividendos';

  listar(): Observable<ListaDividendos> {
    return this.http.get<ListaDividendos>(this.url);
  }

  obtener(id: number): Observable<Dividendo> {
    return this.http.get<Dividendo>(`${this.url}/${id}`);
  }

  registrar(dividendo: CrearDividendo): Observable<Dividendo> {
    return this.http.post<Dividendo>(this.url, dividendo);
  }
}
