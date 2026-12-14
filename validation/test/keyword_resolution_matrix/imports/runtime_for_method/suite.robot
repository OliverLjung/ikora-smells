*** Settings ***

*** Test Cases ***
Import runtime_for_method
    FOR    ${x}    IN    one
        IF    $x.startswith("o")
            Import Resource    marker.resource
        END
    END
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
