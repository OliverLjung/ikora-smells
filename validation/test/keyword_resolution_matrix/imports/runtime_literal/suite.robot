*** Settings ***

*** Test Cases ***
Import runtime_literal
    Import Resource    marker.resource
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
