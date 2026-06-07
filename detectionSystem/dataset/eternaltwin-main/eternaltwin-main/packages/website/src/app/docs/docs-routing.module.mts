import { NgModule } from "@angular/core";
import { RouterModule, Routes } from "@angular/router";

import { DocsViewComponent } from "./docs-view.component.mjs";

const routes: Routes = [
  {path: "**", component: DocsViewComponent},
];

@NgModule({
  imports: [RouterModule.forChild(routes)],
  exports: [RouterModule],
})
export class DocsRoutingModule {
}
