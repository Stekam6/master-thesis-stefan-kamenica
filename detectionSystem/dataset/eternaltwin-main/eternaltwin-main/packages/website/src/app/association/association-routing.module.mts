import { NgModule } from "@angular/core";
import { RouterModule, Routes } from "@angular/router";

import { AssociationViewComponent } from "./association-view.component.mjs";

const routes: Routes = [
  {path: "", component: AssociationViewComponent},
];

@NgModule({
  imports: [RouterModule.forChild(routes)],
  exports: [RouterModule],
})
export class AssociationRoutingModule {
}
