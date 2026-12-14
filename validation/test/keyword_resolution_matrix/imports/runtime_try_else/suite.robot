*** Settings ***

*** Test Cases ***
Import runtime_try_else
    TRY
        No Operation
    EXCEPT
        No Operation
    ELSE
        Import Resource    marker.resource
    END
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
