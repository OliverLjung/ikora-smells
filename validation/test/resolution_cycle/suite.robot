*** Settings ***
Resource         res/cyc_a.resource
Resource         res/tri_a.resource
Resource         res/ok_a.resource

*** Test Cases ***
C01 Name From A Variable File In A Resource That Imports Its Importer Back
    Run Cycle

C01a Name From A Variable File In A Resource On A Ring Of Three Imports
    Run Ring

C01b Name From A Variable File In A Resource Without A Cycle
    Run Plain
