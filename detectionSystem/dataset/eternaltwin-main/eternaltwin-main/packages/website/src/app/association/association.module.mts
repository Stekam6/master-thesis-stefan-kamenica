import { NgModule } from "@angular/core";

import { SharedModule } from "../shared/shared.module.mjs";
import { AssociationRoutingModule } from "./association-routing.module.mjs";
import { AssociationViewComponent } from "./association-view.component.mjs";

@NgModule({
  declarations: [AssociationViewComponent],
  imports: [
    AssociationRoutingModule,
    SharedModule,
  ],
})
export class AssociationModule {
}
