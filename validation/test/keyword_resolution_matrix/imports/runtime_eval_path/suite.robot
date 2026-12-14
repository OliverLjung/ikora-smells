*** Settings ***

*** Test Cases ***
Import runtime_eval_path
    ${path}=    Evaluate    __import__('codecs').decode('znexre.erfbhepr', 'rot_13')
    Import Resource    ${path}
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported

