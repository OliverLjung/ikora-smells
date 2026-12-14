*** Settings ***

*** Test Cases ***
Import runtime_try_finally
    TRY
        No Operation
    FINALLY
        Import Resource    marker.resource
    END
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
