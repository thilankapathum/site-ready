import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';

import { ManagerDashboardComponent } from './manager-dashboard.component';
import { EngineerStatsResponse } from '../../../models/api.models';

describe('ManagerDashboardComponent', () => {
  let component: ManagerDashboardComponent;
  let fixture: ComponentFixture<ManagerDashboardComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ManagerDashboardComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    })
    .compileComponents();

    fixture = TestBed.createComponent(ManagerDashboardComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('openSearch carries engineer, table filters and status; omits empty filters', () => {
    const nav = spyOn(TestBed.inject(Router), 'navigate');
    const e = { engineerId: 'eng-1' } as EngineerStatsResponse;

    component.vendorFilter = 'ven-1';
    component.projectFilter.set('BTAMP4');
    component.openSearch(e, 'PENDING_REVIEW');
    expect(nav).toHaveBeenCalledWith(['/search'], { queryParams: {
      engineerId: 'eng-1', vendorCompanyId: 'ven-1', project: 'BTAMP4', status: 'PENDING_REVIEW' } });

    component.vendorFilter = '';
    component.projectFilter.set('');
    component.openSearch(e);
    expect(nav).toHaveBeenCalledWith(['/search'], { queryParams: { engineerId: 'eng-1' } });
  });
});
