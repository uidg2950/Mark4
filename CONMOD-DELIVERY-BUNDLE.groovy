#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
def parsing_rule
def checkout_to
def clone_timeout_minutes = 20
String properties_file = "${env.JOB_BASE_NAME}.properties"

// Nodes
def build_node = 'conmod_baseline_build && dsu16 && conmod'
String metrics_node = util.metrics_node
def windows_node = 'release_plan'
def packing_node = 'dsu16'

// Git - conmod-cm
def conmod_cm_branch = params.CM_BRANCH ? params.CM_BRANCH : 'master'
def conmod_cm_remote = 'buic-scm:p1/project/common/conmod-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
String stash_name = 'build-properties'
String otc_signing_jobname = 'CONMOD-OTC-BUILD'
String artifacts_jobname = 'CONMOD-ARTIFACTS'
String metafiles_updater_jobname = 'CONMOD-METAFILES-UPDATER'
String verify_jobname = 'CONMOD-VERIFY-DELIVERY-PACKAGE'
String upload_jobname = 'ESO-TOOLS/ESO-DELIVERY-SDK'
String notification_jobname = 'CONMOD-NOTIFICATION'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'DELIVERY_TYPE=' + params.DELIVERY_TYPE,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'RELEASE_ID=' + params.RELEASE_ID,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
    'OTC_SIGNING=' + params.OTC_SIGNING,
    'OTC_USERDOMAIN=' + params.OTC_USERDOMAIN,
    'OTC_USERID=' + params.OTC_USERID,
    'OTC_PASSWORD=' + params.OTC_PASSWORD,
    'ARTIFACTS=' + params.ARTIFACTS,
    'METAFILES=' + params.METAFILES,
    'ADDITIONAL_METAFILES=' + params.ADDITIONAL_METAFILES,
    'VERIFY=' + params.VERIFY,
    'UPLOAD=' + params.UPLOAD,
    'UPLOAD_FILES=' + params.UPLOAD_FILES,
    'CUSTOMER_NOTIFICATION=' + params.CUSTOMER_NOTIFICATION,
    'EXTRAS=' + params.EXTRAS,
    'COMMENTS=' + params.COMMENTS,
    'SEND_TO=' + params.SEND_TO,
    'CM_BRANCH=' + params.CM_BRANCH,
    'BUILD_NOTES=' + params.BUILD_NOTES,
/* From gerrit trigger*/
/* From script */
]

/* Main Execution */
node(build_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers/conmod-cm"
    parsing_rule = "${checkout_to}/config/parsing/sdk"

    deleteDir()   /* Cleaning for Next Execution */

    sh "touch ${workspace}/$properties_file"
    env_list.add('WORKSPACE=' + workspace)

    try {
        timestamps {
            /***********************************************/
            stage_name = 'OTC-SIGNING'
            /***********************************************/
            stage("${stage_name}")
            {
                /* OTC Trigger */
                if (params.OTC_SIGNING) {
                    parameter_list = [
                        string(name: 'RELEASE_ID', value: env.RELEASE_ID),               /* conmod-sa515m-3.y */
                        string(name: 'CONMOD_CM_BRANCH', value: env.CM_BRANCH),
                        string(name: 'OTC_BASELINE', value: env.BASELINE_VERSION),      /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'OTC_USERDOMAIN', value: env.OTC_USERDOMAIN),
                        string(name: 'OTC_USERID', value: env.OTC_USERID),
                        string(name: 'OTC_PASSWORD', value: env.OTC_PASSWORD),
                    ]

                    echo "> Otc-check Jobname: '${otc_signing_jobname}'"
                    build job: otc_signing_jobname,
                    wait: true,
                    parameters: parameter_list
                } /* End of OTC Trigger */
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'ARTIFACTS'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Artifacts Trigger */
                if (params.ARTIFACTS) {
                    parameter_list = [
                        string(name: 'DELIVERY_TYPE', value: env.DELIVERY_TYPE),          /* Engineering Drop / Continental Release / Pre Release */
                        string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),          /* sa515m */
                        string(name: 'RELEASE_ID', value: env.RELEASE_ID),                /* otp-sa515m-thick-3.y */
                        string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),    /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'CM_BRANCH', value: env.CM_BRANCH),
                    ]

                    echo "> Artifacts Jobname: '${artifacts_jobname}' > ${parameter_list.toString()}"
                    build job: artifacts_jobname,
                    wait: true,
                    parameters: parameter_list
                } /* End of Artifacts Trigger */
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'METAFILES'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Metafiles Trigger */
                if (params.METAFILES) {
                    parameter_list = [
                        string(name: 'DELIVERY_TYPE', value: env.DELIVERY_TYPE),          /* Engineering Drop / Continental Release / Pre Release */
                        string(name: 'RELEASE_ID', value: env.RELEASE_ID),                /* otp-sa515m-thick-3.y */
                        string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),    /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'ADDITIONAL_METAFILES', value: env.ADDITIONAL_METAFILES),    /* Additional documents */
                        string(name: 'CM_BRANCH', value: env.CM_BRANCH),
                    ]

                    echo "> Metafiles Jobname: '${metafiles_updater_jobname}' > ${parameter_list.toString()}"
                    build job: metafiles_updater_jobname,
                    wait: true,
                    parameters: parameter_list
                } /* End of Metafiles Trigger */
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'VERIFY'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Verifier Trigger */
                if (params.VERIFY) {
                    parameter_list = [
                        string(name: 'DELIVERY_TYPE', value: env.DELIVERY_TYPE),
                        string(name: 'RELEASE_ID', value: env.RELEASE_ID),                /* otp-sa515m-thick-3.y */
                        string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),    /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'CM_BRANCH', value: env.CM_BRANCH),
                    ]

                    echo "> Verifier Jobname: '${verify_jobname}' > ${parameter_list.toString()}"
                    build job: verify_jobname,
                    wait: true,
                    parameters: parameter_list
                } /* End of Verifier Trigger */
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'UPLOAD'
            /***********************************************/
            stage("${stage_name}")
            {
                if (params.UPLOAD) {
                    def raw_version = (env.BASELINE_VERSION =~ /[\s\S]*?-[\s\S]*?-([a-z]*\S*\d*)/).collect{it.last()}[0]

                    switch (env.DELIVERY_TYPE) {
                        case 'Engineering Drop':
                            file_list = file_list + ';sdk/tp_sdk*.zip'
                            destination_path = "ConMOD/ConMOD Deliveries Continental/ENGINEERING DROP/SDK SA515M v${raw_version}"
                        case 'PreRelease' :
                            file_list = file_list + ';otc/tp_sdk*.zip'
                            destination_path = "ConMOD/ConMOD Deliveries Continental/PreReleases/SDK SA515M v${raw_version}"
                        case 'Continental Release' :
                            file_list = file_list + ';otc/tp_sdk*.zip'
                            destination_path = "ConMOD/ConMOD Deliveries Continental/SDK SA515M v${raw_version}"
                        break
                    }

                    parameter_list = [
                        string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),    /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'DESTINATION_PATH', value: destination_path),
                        string(name: 'UPLOAD_FILES', value: file_list),
                        string(name: 'CONMOD_CM_BRANCH', value: env.CM_BRANCH),
                    ]

                    echo "> Upload Jobname: '${upload_jobname}' > ${parameter_list.toString()}"
                    def upload_job = build job: upload_jobname,
                    wait: true,
                    parameters: parameter_list

                    env.etf_id = upload_job.getBuildVariables()['etf_id']
                } /* End of Upload Trigger */
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'NOTIFICATION'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Notifications Trigger */
                if (params.CUSTOMER_NOTIFICATION) {
                    parameter_list = [
                        string(name: 'DELIVERY_TYPE', value: env.DELIVERY_TYPE),                                /* Engineering Drop / Continental Release / Pre Release */
                        string(name: 'BASELINE_NAME', value: env.BASELINE_VERSION),                             /* otp-sa515m-thick-3.1.0.0 */
                        string(name: 'ETF_URL', value: "https://etf.esolutions.de/user/?etf_id=${env.etf_id}"), /* https://etf.esolutions.de/user/?etf_id=${ID} */
                        string(name: 'EXTRAS', value: env.EXTRAS),                                              /* Observations or Highlights */
                        string(name: 'COMMENTS', value: env.COMMENTS),
                        string(name: 'SEND_TO', value: env.SEND_TO),
                    ]

                    echo "> Notification Jobname: '${notification_jobname}' > ${parameter_list.toString()}"
                    build job: notification_jobname,
                    wait: true,
                    parameters: parameter_list
                } /* End of Notifications Trigger */
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */
        }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = util.updateList("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        util.saveEnvironment(workspace, properties_file, stash_name)
        env_list = util.updateEnvironment(stash_name, properties_file, env_list)
        withEnv(env_list) {
            currentBuild.description = "${env.BASELINE_VERSION}"
        } /* withEnv */
    } /* finally */
} /* node */
/* End Main Execution */
