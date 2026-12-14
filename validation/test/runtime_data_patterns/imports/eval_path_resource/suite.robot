*** Settings ***
Library    OperatingSystem
Library    String

*** Test Cases ***
eval_path_resource
    ${name}    Evaluate    __import__("pathlib").Path(r'''${CURDIR}''', 'file.txt').read_text()
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
