*** Settings ***

*** Test Cases ***
Import runtime_method_path
    &{values}=    Create Dictionary    path=marker.resource
    ${path}=    Call Method    ${values}    pop    path
    Import Resource    ${path}
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
