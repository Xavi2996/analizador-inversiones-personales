import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CrearDividendo, Dividendo, ListaDividendos } from './dividendo.model';
import { DividendoService } from './dividendo.service';

const DIVIDENDO: Dividendo = {
  id: 2,
  activoId: 1,
  simbolo: 'IVV',
  nombreActivo: 'iShares Core S&P 500 ETF',
  fechaDividendo: '2026-09-26',
  montoBruto: 1.42,
  retencion: 0.43,
  otrosCargos: 0,
  montoNeto: 0.99,
  reinvertido: false,
  comentario: null,
};

const NUEVO_DIVIDENDO: CrearDividendo = {
  activoId: 1,
  fechaDividendo: '2026-09-26',
  montoBruto: 1.42,
  retencion: 0.43,
  otrosCargos: 0,
  reinvertido: false,
  comentario: null,
};

const LISTA: ListaDividendos = {
  dividendos: [DIVIDENDO],
  totalMontoBruto: 1.42,
  totalRetencion: 0.43,
  totalOtrosCargos: 0,
  totalMontoNeto: 0.99,
  porcentajeMontoNeto: 69.72,
  porcentajeDescuentos: 30.28,
  conteo: 1,
};

describe('DividendoService', () => {
  let servicio: DividendoService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(DividendoService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lista los dividendos con GET /api/v1/dividendos sin parámetros', () => {
    let resultado: ListaDividendos | undefined;
    servicio.listar().subscribe((lista) => (resultado = lista));

    const solicitud = http.expectOne('/api/v1/dividendos');
    expect(solicitud.request.method).toBe('GET');
    expect(solicitud.request.params.keys()).toEqual([]);
    solicitud.flush(LISTA);

    expect(resultado).toEqual(LISTA);
  });

  it('obtiene un dividendo con GET /api/v1/dividendos/{id}', () => {
    let resultado: Dividendo | undefined;
    servicio.obtener(2).subscribe((dividendo) => (resultado = dividendo));

    const solicitud = http.expectOne('/api/v1/dividendos/2');
    expect(solicitud.request.method).toBe('GET');
    solicitud.flush(DIVIDENDO);

    expect(resultado).toEqual(DIVIDENDO);
  });

  it('registra un dividendo con POST sin enviar el monto neto', () => {
    let resultado: Dividendo | undefined;
    servicio.registrar(NUEVO_DIVIDENDO).subscribe((dividendo) => (resultado = dividendo));

    const solicitud = http.expectOne('/api/v1/dividendos');
    expect(solicitud.request.method).toBe('POST');
    expect(solicitud.request.body).toEqual(NUEVO_DIVIDENDO);
    expect(solicitud.request.body).not.toHaveProperty('montoNeto');
    solicitud.flush(DIVIDENDO, { status: 201, statusText: 'Created' });

    expect(resultado).toEqual(DIVIDENDO);
  });

  it('propaga el 400 DATOS_INVALIDOS con sus errores de campo', () => {
    let error: HttpErrorResponse | undefined;
    servicio
      .registrar({ ...NUEVO_DIVIDENDO, retencion: 2 })
      .subscribe({ error: (e: HttpErrorResponse) => (error = e) });

    const cuerpoError = {
      estadoHttp: 400,
      codigo: 'DATOS_INVALIDOS',
      mensaje: 'La solicitud contiene datos inválidos.',
      erroresCampos: [
        {
          campo: 'montoBruto',
          mensaje: 'La retención y los otros cargos no pueden superar el monto bruto.',
        },
      ],
    };
    http
      .expectOne('/api/v1/dividendos')
      .flush(cuerpoError, { status: 400, statusText: 'Bad Request' });

    expect(error?.status).toBe(400);
    expect(error?.error).toEqual(cuerpoError);
  });

  it('propaga el 404 DIVIDENDO_NO_ENCONTRADO', () => {
    let error: HttpErrorResponse | undefined;
    servicio.obtener(999).subscribe({ error: (e: HttpErrorResponse) => (error = e) });

    http
      .expectOne('/api/v1/dividendos/999')
      .flush({ codigo: 'DIVIDENDO_NO_ENCONTRADO' }, { status: 404, statusText: 'Not Found' });

    expect(error?.status).toBe(404);
    expect(error?.error.codigo).toBe('DIVIDENDO_NO_ENCONTRADO');
  });
});
