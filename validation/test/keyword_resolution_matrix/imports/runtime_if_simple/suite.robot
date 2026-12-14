*** Settings ***

*** Test Cases ***
Import runtime_if_simple
    IF    ${True}
        Import Resource    marker.resource
    END
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
